package com.housingplatform.exhibition.service.impl;

import com.housingplatform.exhibition.config.LiveKitProperties;
import com.housingplatform.exhibition.domain.LiveBroadcast;
import com.housingplatform.exhibition.domain.LiveBroadcast.BroadcastStatus;
import com.housingplatform.exhibition.domain.LiveBroadcast.BroadcasterRole;
import com.housingplatform.exhibition.dto.AdminLiveBroadcastResponse;
import com.housingplatform.exhibition.dto.LiveBroadcastResponse;
import com.housingplatform.exhibition.dto.LiveGoLiveRequest;
import com.housingplatform.exhibition.dto.LiveTokenResponse;
import com.housingplatform.exhibition.repository.LiveBroadcastRepository;
import com.housingplatform.exhibition.service.LiveBroadcastService;
import com.housingplatform.exhibition.service.LiveKitRoomService;
import com.housingplatform.exhibition.service.LiveKitTokenService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LiveBroadcastServiceImpl implements LiveBroadcastService {

    private static final long PUBLISH_TTL_SECONDS = 3 * 3600L;
    private static final long VIEWER_TTL_SECONDS = 3 * 3600L;
    private static final int RATE_LIMIT_WINDOW_MINUTES = 60;
    private static final int RATE_LIMIT_MAX_PER_WINDOW = 5;

    private static final int MAX_PENDING_COHOSTS = 20;

    private final LiveBroadcastRepository repository;
    private final com.housingplatform.exhibition.repository.LiveCohostRequestRepository
            cohostRepository;
    private final LiveKitTokenService tokenService;
    private final LiveKitRoomService roomService;
    private final com.housingplatform.exhibition.service.LiveKitIngressService ingressService;
    private final com.housingplatform.exhibition.service.LiveKitEgressService egressService;
    private final com.housingplatform.exhibition.repository.SimulcastTargetRepository
            targetRepository;
    private final com.housingplatform.shared.service.DisplaySettingsService displaySettingsService;
    private final LiveKitProperties properties;

    @Override
    @Transactional
    public LiveBroadcastResponse requestGoLive(LiveGoLiveRequest request, String ip) {
        String name = request.name() == null ? "" : request.name().trim();
        String title = request.title() == null ? "" : request.title().trim();
        if (name.isBlank()) {
            throw new BusinessException("Your name is required.");
        }
        if (title.isBlank()) {
            throw new BusinessException("A stream title is required.");
        }
        if (ip != null && !ip.isBlank()) {
            long recent =
                    repository.countByRequesterIpAndCreatedAtAfter(
                            ip, LocalDateTime.now().minusMinutes(RATE_LIMIT_WINDOW_MINUTES));
            if (recent >= RATE_LIMIT_MAX_PER_WINDOW) {
                throw new BusinessException(
                        "Too many go-live requests from this device. Try again later.");
            }
        }
        String email = request.email() == null ? null : request.email().trim();
        String company =
                request.company() == null || request.company().isBlank()
                        ? null
                        : request.company().trim();

        // Visitors may be anonymous; exhibitors need a signed-in account; organizer broadcasting is
        // reserved for admins / super-admins (the event staff).
        BroadcasterRole role = parseRole(request.role());
        java.util.UUID userId =
                com.housingplatform.shared.security.UserContext.getCurrentUserIdOrNull();
        if (role == BroadcasterRole.ORGANIZER) {
            boolean isAdmin =
                    userId != null
                            && (com.housingplatform.shared.security.UserContext.hasScope(
                                            com.housingplatform.shared.security.PortalScope.ADMIN)
                                    || com.housingplatform.shared.security.UserContext.hasScope(
                                            com.housingplatform.shared.security.PortalScope
                                                    .SUPER_ADMIN));
            if (!isAdmin) {
                throw new BusinessException("Only an admin can broadcast as an organizer.");
            }
        } else if (role == BroadcasterRole.EXHIBITOR && userId == null) {
            throw new BusinessException("Please sign in to broadcast as an exhibitor.");
        }

        // Organizers are admins/super-admins (checked above), so their streams are
        // auto-approved — one-click go-live for staff. Visitor/exhibitor streams
        // still start as REQUESTED and wait for an organizer to approve.
        BroadcastStatus initialStatus =
                role == BroadcasterRole.ORGANIZER
                        ? BroadcastStatus.APPROVED
                        : BroadcastStatus.REQUESTED;

        String manageKey = newManageKey();
        LiveBroadcast saved =
                repository.save(
                        LiveBroadcast.builder()
                                .room("ebc-" + UUID.randomUUID().toString().substring(0, 12))
                                .title(title)
                                .broadcasterName(name)
                                .broadcasterEmail(email == null || email.isBlank() ? null : email)
                                .broadcasterUserId(userId)
                                .broadcasterRole(role)
                                .companyName(company)
                                .status(initialStatus)
                                .requesterIp(ip)
                                .manageKeyHash(sha256Hex(manageKey))
                                .build());
        return LiveBroadcastResponse.withManageKey(saved, manageKey);
    }

    @Override
    @Transactional
    public LiveTokenResponse publishToken(UUID id, String manageKey) {
        LiveBroadcast b = find(id);
        if (b.getStatus() != BroadcastStatus.APPROVED && b.getStatus() != BroadcastStatus.LIVE) {
            throw new BusinessException("This broadcast has not been approved to go live.");
        }
        assertBroadcaster(b, manageKey, false, "You are not allowed to broadcast this stream.");
        if (b.getStatus() == BroadcastStatus.APPROVED) {
            b.setStatus(BroadcastStatus.LIVE);
            repository.save(b);
            maybeAutoSimulcast(b);
            // Recording is started separately by the client once it has published (it needs the
            // track
            // ids) via startRecording(); TrackComposite egress can't attach before any tracks
            // exist.
        }
        String token =
                tokenService.mint(
                        "pub-" + b.getId(),
                        b.getBroadcasterName(),
                        b.getRoom(),
                        true,
                        false,
                        PUBLISH_TTL_SECONDS);
        return new LiveTokenResponse(properties.getUrl(), token, b.getRoom(), b.getHlsUrl());
    }

    @Override
    @Transactional(readOnly = true)
    public LiveTokenResponse viewerToken(UUID id, String viewerName) {
        LiveBroadcast b = find(id);
        if (b.getStatus() != BroadcastStatus.LIVE) {
            throw new BusinessException("This broadcast is not live.");
        }
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        // The display name shows next to a viewer's live-chat messages. Sanitize and cap it;
        // fall back to a friendly guest handle so anonymous viewers still have a name.
        String name = viewerName == null ? "" : viewerName.replaceAll("[\\r\\n]", " ").trim();
        if (name.length() > 40) {
            name = name.substring(0, 40);
        }
        if (name.isBlank()) {
            name = "Guest " + suffix.substring(0, 4);
        }
        String token =
                tokenService.mint(
                        "view-" + suffix, name, b.getRoom(), false, false, VIEWER_TTL_SECONDS);
        return new LiveTokenResponse(properties.getUrl(), token, b.getRoom(), b.getHlsUrl());
    }

    @Override
    @Transactional(readOnly = true)
    public LiveBroadcastResponse get(UUID id) {
        return LiveBroadcastResponse.from(find(id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<LiveBroadcastResponse> listLive() {
        return repository.findByStatusOrderByUpdatedAtDesc(BroadcastStatus.LIVE).stream()
                .map(LiveBroadcastResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<LiveBroadcastResponse> listReplays() {
        return repository
                .findTop50ByStatusAndRecordingUrlIsNotNullOrderByUpdatedAtDesc(
                        BroadcastStatus.ENDED)
                .stream()
                .map(LiveBroadcastResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AdminLiveBroadcastResponse> adminList(String status, Pageable pageable) {
        BroadcastStatus parsed = parseStatus(status);
        Page<LiveBroadcast> page =
                parsed == null
                        ? repository.findAll(pageable)
                        : repository.findByStatus(parsed, pageable);
        return page.map(AdminLiveBroadcastResponse::from);
    }

    @Override
    @Transactional
    public com.housingplatform.exhibition.dto.IngressResponse createIngress(UUID id, String type) {
        LiveBroadcast b = find(id);
        var ingress = ingressService.createIngress(b.getRoom(), b.getTitle(), type);
        b.setIngressId(ingress.ingressId());
        // The encoder connecting makes it live; reflect that so it surfaces on the wall.
        b.setStatus(BroadcastStatus.LIVE);
        repository.save(b);
        return ingress;
    }

    @Override
    @Transactional
    public AdminLiveBroadcastResponse startSimulcast(UUID id, java.util.List<UUID> targetIds) {
        LiveBroadcast b = find(id);
        if (b.getStatus() != BroadcastStatus.LIVE) {
            throw new BusinessException("Only a live broadcast can be simulcast to social media.");
        }
        if (b.getEgressId() != null && !b.getEgressId().isBlank()) {
            throw new BusinessException("This broadcast is already being simulcast.");
        }
        java.util.List<com.housingplatform.exhibition.domain.SimulcastTarget> targets =
                (targetIds == null || targetIds.isEmpty())
                        ? targetRepository.findAllByOrderByCreatedAtAsc().stream()
                                .filter(
                                        com.housingplatform.exhibition.domain.SimulcastTarget
                                                ::isEnabled)
                                .toList()
                        : targetRepository.findAllById(targetIds);
        java.util.List<String> urls =
                targets.stream()
                        .filter(com.housingplatform.exhibition.domain.SimulcastTarget::isEnabled)
                        .map(com.housingplatform.exhibition.domain.SimulcastTarget::fullUrl)
                        .filter(u -> u != null && !u.isBlank() && !u.endsWith("/"))
                        .toList();
        if (urls.isEmpty()) {
            throw new BusinessException(
                    "No enabled social destinations with a stream key were selected.");
        }
        String egressId = egressService.startRtmp(b.getRoom(), urls);
        b.setEgressId(egressId);
        return AdminLiveBroadcastResponse.from(repository.save(b));
    }

    @Override
    @Transactional
    public AdminLiveBroadcastResponse stopSimulcast(UUID id) {
        LiveBroadcast b = find(id);
        if (b.getEgressId() != null && !b.getEgressId().isBlank()) {
            egressService.stop(b.getEgressId());
            b.setEgressId(null);
        }
        return AdminLiveBroadcastResponse.from(repository.save(b));
    }

    @Override
    @Transactional
    public AdminLiveBroadcastResponse approve(UUID id) {
        LiveBroadcast b = find(id);
        if (b.getStatus() == BroadcastStatus.REQUESTED
                || b.getStatus() == BroadcastStatus.REJECTED) {
            b.setStatus(BroadcastStatus.APPROVED);
        }
        return AdminLiveBroadcastResponse.from(repository.save(b));
    }

    @Override
    @Transactional
    public AdminLiveBroadcastResponse reject(UUID id) {
        LiveBroadcast b = find(id);
        if (b.getStatus() == BroadcastStatus.LIVE) {
            if (b.getRecordingEgressId() != null && !b.getRecordingEgressId().isBlank()) {
                egressService.stop(b.getRecordingEgressId());
                b.setRecordingEgressId(null);
            }
            if (b.getEgressId() != null && !b.getEgressId().isBlank()) {
                egressService.stop(b.getEgressId());
                b.setEgressId(null);
            }
            roomService.deleteRoom(b.getRoom());
        }
        b.setStatus(BroadcastStatus.REJECTED);
        return AdminLiveBroadcastResponse.from(repository.save(b));
    }

    @Override
    @Transactional
    public AdminLiveBroadcastResponse end(UUID id) {
        return AdminLiveBroadcastResponse.from(endInternal(find(id)));
    }

    @Override
    @Transactional
    public LiveBroadcastResponse endByBroadcaster(UUID id, String manageKey) {
        LiveBroadcast b = find(id);
        assertBroadcaster(b, manageKey, true, "You are not allowed to end this stream.");
        // Idempotent: ending an already-ended/rejected broadcast is a no-op.
        if (b.getStatus() == BroadcastStatus.ENDED || b.getStatus() == BroadcastStatus.REJECTED) {
            return LiveBroadcastResponse.from(b);
        }
        return LiveBroadcastResponse.from(endInternal(b));
    }

    /** Shared teardown: stop recording + simulcast egress, drop ingress, close the room. */
    private LiveBroadcast endInternal(LiveBroadcast b) {
        if (b.getRecordingEgressId() != null && !b.getRecordingEgressId().isBlank()) {
            egressService.stop(b.getRecordingEgressId());
            b.setRecordingEgressId(null);
        }
        if (b.getEgressId() != null && !b.getEgressId().isBlank()) {
            egressService.stop(b.getEgressId());
            b.setEgressId(null);
        }
        if (b.getIngressId() != null) {
            ingressService.deleteIngress(b.getIngressId());
        }
        roomService.deleteRoom(b.getRoom());
        b.setStatus(BroadcastStatus.ENDED);
        return repository.save(b);
    }

    /**
     * If auto-simulcast is enabled in display settings, start an egress to all enabled destinations
     * when a broadcast goes live. Best-effort: never blocks the broadcaster's publish token.
     */
    private void maybeAutoSimulcast(LiveBroadcast b) {
        if (b.getEgressId() != null && !b.getEgressId().isBlank()) {
            return;
        }
        try {
            if (!displaySettingsService.getDisplaySettings().isExhibitionLiveAutoSimulcast()) {
                return;
            }
            java.util.List<String> urls =
                    targetRepository.findAllByOrderByCreatedAtAsc().stream()
                            .filter(
                                    com.housingplatform.exhibition.domain.SimulcastTarget
                                            ::isEnabled)
                            .map(com.housingplatform.exhibition.domain.SimulcastTarget::fullUrl)
                            .filter(u -> u != null && !u.isBlank() && !u.endsWith("/"))
                            .toList();
            if (urls.isEmpty()) {
                return;
            }
            // Pre-create the room so the composite egress can attach before the broadcaster
            // connects.
            roomService.createRoom(b.getRoom());
            String egressId = egressService.startRtmp(b.getRoom(), urls);
            b.setEgressId(egressId);
            repository.save(b);
        } catch (Exception e) {
            // Auto-simulcast is a convenience; never fail the go-live because of it.
        }
    }

    // --- Co-hosting ------------------------------------------------------------

    @Override
    @Transactional
    public com.housingplatform.exhibition.dto.CohostRequestResponse requestCohost(
            UUID broadcastId, String name) {
        LiveBroadcast b = find(broadcastId);
        if (b.getStatus() != BroadcastStatus.LIVE) {
            throw new BusinessException("You can only ask to join a broadcast that is live.");
        }
        String display = name == null ? "" : name.replaceAll("[\\r\\n]", " ").trim();
        if (display.length() > 40) {
            display = display.substring(0, 40);
        }
        if (display.isBlank()) {
            display = "Guest " + UUID.randomUUID().toString().substring(0, 4);
        }
        if (cohostRepository.countByBroadcastIdAndStatus(
                        broadcastId,
                        com.housingplatform.exhibition.domain.LiveCohostRequest.CohostStatus
                                .PENDING)
                >= MAX_PENDING_COHOSTS) {
            throw new BusinessException(
                    "Too many pending join requests. Please try again shortly.");
        }
        var saved =
                cohostRepository.save(
                        com.housingplatform.exhibition.domain.LiveCohostRequest.builder()
                                .broadcastId(broadcastId)
                                .displayName(display)
                                .participantIdentity(
                                        "cohost-" + UUID.randomUUID().toString().substring(0, 8))
                                .status(
                                        com.housingplatform.exhibition.domain.LiveCohostRequest
                                                .CohostStatus.PENDING)
                                .requesterUserId(
                                        com.housingplatform.shared.security.UserContext
                                                .getCurrentUserIdOrNull())
                                .build());
        return com.housingplatform.exhibition.dto.CohostRequestResponse.from(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<com.housingplatform.exhibition.dto.CohostRequestResponse> listPendingCohosts(
            UUID broadcastId, String manageKey) {
        assertBroadcaster(
                find(broadcastId),
                manageKey,
                true,
                "Only the broadcaster can see co-host requests.");
        return cohostRepository
                .findByBroadcastIdAndStatusOrderByCreatedAtAsc(
                        broadcastId,
                        com.housingplatform.exhibition.domain.LiveCohostRequest.CohostStatus
                                .PENDING)
                .stream()
                .map(com.housingplatform.exhibition.dto.CohostRequestResponse::from)
                .toList();
    }

    @Override
    @Transactional
    public com.housingplatform.exhibition.dto.CohostRequestResponse decideCohost(
            UUID broadcastId, UUID requestId, boolean approve, String manageKey) {
        LiveBroadcast b = find(broadcastId);
        // Only the broadcaster (signed-in owner, or the holder of the manage key) or staff
        // moderates.
        assertBroadcaster(b, manageKey, true, "Only the broadcaster can approve co-hosts.");
        var req =
                cohostRepository
                        .findByIdAndBroadcastId(requestId, broadcastId)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("Co-host request", requestId));
        req.setStatus(
                approve
                        ? com.housingplatform.exhibition.domain.LiveCohostRequest.CohostStatus
                                .APPROVED
                        : com.housingplatform.exhibition.domain.LiveCohostRequest.CohostStatus
                                .DENIED);
        return com.housingplatform.exhibition.dto.CohostRequestResponse.from(
                cohostRepository.save(req));
    }

    @Override
    @Transactional(readOnly = true)
    public LiveTokenResponse cohostToken(UUID broadcastId, UUID requestId) {
        LiveBroadcast b = find(broadcastId);
        if (b.getStatus() != BroadcastStatus.LIVE) {
            throw new BusinessException("This broadcast is not live.");
        }
        var req =
                cohostRepository
                        .findByIdAndBroadcastId(requestId, broadcastId)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("Co-host request", requestId));
        if (req.getStatus()
                != com.housingplatform.exhibition.domain.LiveCohostRequest.CohostStatus.APPROVED) {
            throw new BusinessException("Your request to join has not been approved yet.");
        }
        // Publish token for the same room: the co-host may send audio/video and subscribe to
        // others.
        String token =
                tokenService.mint(
                        req.getParticipantIdentity(),
                        req.getDisplayName(),
                        b.getRoom(),
                        true,
                        false,
                        PUBLISH_TTL_SECONDS);
        return new LiveTokenResponse(properties.getUrl(), token, b.getRoom(), b.getHlsUrl());
    }

    /**
     * Authorize an action as "the broadcaster". Secured roles (exhibitor/organizer) require the
     * signed-in owner; anonymous visitor streams treat the broadcast id as the capability.
     */
    /**
     * Who may act as the broadcaster of {@code b}:
     *
     * <ul>
     *   <li>Exhibitor / organizer streams: the signed-in account that requested it.
     *   <li>Visitor streams: whoever holds the manage key returned by the go-live request. Streams
     *       created before keys existed have no hash and keep the old (open) behaviour.
     *   <li>Staff (admin / super-admin) for moderation actions ({@code staffMayAct}), so an
     *       organizer can always end or moderate a stream.
     * </ul>
     */
    void assertBroadcaster(LiveBroadcast b, String manageKey, boolean staffMayAct, String message) {
        if (staffMayAct && isStaff()) {
            return;
        }
        if (b.getBroadcasterRole() == BroadcasterRole.EXHIBITOR
                || b.getBroadcasterRole() == BroadcasterRole.ORGANIZER) {
            java.util.UUID userId =
                    com.housingplatform.shared.security.UserContext.getCurrentUserIdOrNull();
            if (userId == null
                    || (b.getBroadcasterUserId() != null
                            && !b.getBroadcasterUserId().equals(userId))) {
                throw new BusinessException(message);
            }
            return;
        }
        if (b.getManageKeyHash() == null) {
            return; // legacy visitor stream
        }
        if (manageKey == null
                || manageKey.isBlank()
                || !java.security.MessageDigest.isEqual(
                        b.getManageKeyHash().getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                        sha256Hex(manageKey.trim())
                                .getBytes(java.nio.charset.StandardCharsets.US_ASCII))) {
            throw new BusinessException(message);
        }
    }

    private static boolean isStaff() {
        var auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext()
                        .getAuthentication();
        if (auth == null) {
            return false;
        }
        return com.housingplatform.shared.security.UserContext.isAdmin()
                || com.housingplatform.shared.security.UserContext.isSuperAdmin();
    }

    private static final java.security.SecureRandom KEY_RANDOM = new java.security.SecureRandom();

    static String newManageKey() {
        byte[] bytes = new byte[32];
        KEY_RANDOM.nextBytes(bytes);
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256Hex(String value) {
        try {
            byte[] digest =
                    java.security.MessageDigest.getInstance("SHA-256")
                            .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Start a lightweight MP4 recording of the broadcaster's own audio + video tracks, invoked by
     * the broadcaster's client once it has published (so the track ids exist). Uses TrackComposite
     * egress — no headless Chromium — so it runs on a 1-vCPU host. Best-effort and idempotent; the
     * public replay URL is derived from the deterministic filename and finalized when the stream
     * ends.
     *
     * <p>Note: records the broadcaster only. Compositing co-hosts into one file needs RoomComposite
     * (~4 vCPU) — see {@link
     * com.housingplatform.exhibition.service.LiveKitEgressService#startTrackComposite}.
     */
    @Override
    @Transactional
    public LiveBroadcastResponse startRecording(
            UUID id, String audioTrackId, String videoTrackId, String manageKey) {
        LiveBroadcast b = find(id);
        assertBroadcaster(b, manageKey, false, "You are not allowed to record this stream.");
        // No-op (not an error) when recording is disabled, the stream isn't live, or one is already
        // running — the client calls this unconditionally after publishing.
        if (!properties.isRecordingEnabled()
                || b.getStatus() != BroadcastStatus.LIVE
                || (b.getRecordingEgressId() != null && !b.getRecordingEgressId().isBlank())) {
            return LiveBroadcastResponse.from(b);
        }
        try {
            var rec = egressService.startTrackComposite(b.getRoom(), audioTrackId, videoTrackId);
            if (rec != null) {
                b.setRecordingEgressId(rec.egressId());
                b.setRecordingUrl(
                        properties.getRecordingPublicBase().replaceAll("/+$", "")
                                + "/"
                                + rec.filename());
                repository.save(b);
            }
        } catch (Exception e) {
            // Recording is a convenience; never fail the broadcast because of it.
        }
        return LiveBroadcastResponse.from(b);
    }

    private LiveBroadcast find(UUID id) {
        return repository
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Live broadcast", id));
    }

    private static BroadcasterRole parseRole(String role) {
        String r = role == null ? "" : role.trim().toUpperCase();
        if ("EXHIBITOR".equals(r)) return BroadcasterRole.EXHIBITOR;
        if ("ORGANIZER".equals(r)) return BroadcasterRole.ORGANIZER;
        return BroadcasterRole.VISITOR;
    }

    private static BroadcastStatus parseStatus(String status) {
        if (status == null || status.isBlank()) return null;
        try {
            return BroadcastStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Unknown status: " + status);
        }
    }
}
