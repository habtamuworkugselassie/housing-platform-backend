package com.housingplatform.identity.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.admin.dto.EtradeBusinessDetails;
import com.housingplatform.admin.service.EtradeBusinessService;
import com.housingplatform.admin.service.EtradeRecordPdf;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationDocumentReviewStatus;
import com.housingplatform.identity.domain.OrganizationTinChange;
import com.housingplatform.identity.domain.OrganizationTinChange.EtradeOutcome;
import com.housingplatform.identity.domain.OrganizationTinChange.Status;
import com.housingplatform.identity.dto.EtradeDocumentsResponse;
import com.housingplatform.identity.dto.TinChangeResponse;
import com.housingplatform.identity.dto.TinStatusResponse;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.OrganizationTinChangeRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.identity.service.OrganizationService;
import com.housingplatform.identity.service.OrganizationTinChangeService;
import com.housingplatform.notification.domain.Notification;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.shared.dto.AdminAlert;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.repository.TableQuery;
import com.housingplatform.shared.security.UserContext;
import com.housingplatform.shared.util.PlatformTime;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional
public class OrganizationTinChangeServiceImpl implements OrganizationTinChangeService {

    private final OrganizationTinChangeRepository changes;
    private final OrganizationRepository organizations;
    private final OrganizationService organizationService;
    private final EtradeBusinessService etrade;
    private final EtradeRecordPdf etradeRecordPdf;
    private final UserRepository users;
    private final NotificationRepository notifications;
    private final ApplicationEventPublisher events;
    private final ObjectMapper json;

    /** A TIN others rely on: the company is approved, shows a badge, or its TIN was reviewed. */
    static boolean locked(Organization o) {
        if (o.getTinNumber() == null || o.getTinNumber().isBlank()) return false;
        return o.getStatus() == Organization.OrganizationStatus.APPROVED
                || o.getVerificationLevel() != Organization.VerificationLevel.NONE
                || o.getTinRegistrationReviewStatus() == OrganizationDocumentReviewStatus.APPROVED;
    }

    /** The same TIN however it is spaced or dashed. */
    static boolean sameTin(String a, String b) {
        return digits(a).equals(digits(b));
    }

    private static String digits(String tin) {
        return tin == null ? "" : tin.replaceAll("[\\s\\-/.]", "");
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isLocked(Organization organization) {
        return locked(organization);
    }

    @Override
    @Transactional(readOnly = true)
    public TinStatusResponse status(UUID organizationId) {
        Organization org = requireManaged(organizationId);
        List<TinChangeResponse> history =
                changes.findByOrganizationIdOrderByCreatedAtDesc(organizationId).stream()
                        .map(c -> toResponse(c, org, false))
                        .toList();
        return new TinStatusResponse(
                org.getTinNumber(),
                locked(org),
                history.stream().filter(c -> c.status() == Status.PENDING).findFirst().orElse(null),
                history);
    }

    @Override
    public TinStatusResponse setTin(UUID organizationId, String tin) {
        Organization org = requireManaged(organizationId);
        String normalized = EtradeBusinessService.normalizeTin(tin);
        if (locked(org) && !UserContext.isAdmin()) {
            throw new BusinessException(
                    "The TIN of a verified company is changed with a TIN change request, which an"
                            + " admin reviews");
        }
        if (organizations.existsByTinNumberAndIdNot(normalized, organizationId)) {
            throw new BusinessException("Another company already holds this TIN");
        }
        org.setTinNumber(normalized);
        organizations.save(org);
        return status(organizationId);
    }

    @Override
    public TinChangeResponse request(UUID organizationId, String tin, String reason) {
        Organization org = requireManaged(organizationId);
        String requested = EtradeBusinessService.normalizeTin(tin);
        if (!locked(org)) {
            throw new BusinessException(
                    "This company's TIN is not verified yet: change it in the company's details");
        }
        if (sameTin(requested, org.getTinNumber())) {
            throw new BusinessException("That is the company's TIN already");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessException("Say why the TIN changes");
        }
        if (changes.findFirstByOrganizationIdAndStatus(organizationId, Status.PENDING)
                .isPresent()) {
            throw new BusinessException(
                    "A TIN change already waits for review. Cancel it to ask for another");
        }
        OrganizationTinChange change =
                OrganizationTinChange.builder()
                        .organizationId(organizationId)
                        .currentTin(org.getTinNumber())
                        .requestedTin(requested)
                        .reason(reason.trim())
                        .status(Status.PENDING)
                        .etradeOutcome(EtradeOutcome.UNAVAILABLE)
                        .tinUsedByOther(
                                organizations.existsByTinNumberAndIdNot(requested, organizationId))
                        .requestedByUserId(UserContext.getCurrentUserIdOrNull())
                        .build();
        look(change, org);
        OrganizationTinChange saved = changes.saveAndFlush(change);
        log.info(
                "TIN change {} asked for organization {}: eTrade {}",
                saved.getId(),
                organizationId,
                saved.getEtradeOutcome());
        events.publishEvent(
                AdminAlert.about(
                        saved,
                        "A company asks to change its TIN",
                        org.getName()
                                + " asks to change its TIN."
                                + switch (saved.getEtradeOutcome()) {
                                    case FOUND -> Boolean.FALSE.equals(saved.getEtradeNameMatches())
                                            ? " eTrade holds the new TIN under another name."
                                            : " eTrade knows the new TIN.";
                                    case NOT_FOUND -> " eTrade has no record of the new TIN.";
                                    case UNAVAILABLE -> " eTrade could not be asked.";
                                },
                        "/admin/organization-tin-changes"));
        return toResponse(saved, org, false);
    }

    @Override
    public TinChangeResponse cancel(UUID organizationId, UUID changeId) {
        Organization org = requireManaged(organizationId);
        OrganizationTinChange change = require(changeId);
        if (!change.getOrganizationId().equals(organizationId)) {
            throw new ResourceNotFoundException("TIN change", changeId);
        }
        requirePending(change);
        change.setStatus(Status.CANCELLED);
        change.setReviewedAt(LocalDateTime.now());
        change.setReviewedByUserId(UserContext.getCurrentUserIdOrNull());
        change.setReviewNote("Cancelled by the company");
        return toResponse(changes.save(change), org, false);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<TinChangeResponse> adminList(Map<String, String> params) {
        Page<OrganizationTinChange> page =
                changes.findAll(
                        TableQuery.where(OrganizationTinChange.class, params),
                        // The oldest waiting first: the queue is worked by age.
                        TableQuery.page(
                                OrganizationTinChange.class,
                                params,
                                Sort.by(Sort.Direction.ASC, "createdAt")));
        return TableQuery.describe(
                page.map(
                        c ->
                                toResponse(
                                        c,
                                        organizations.findById(c.getOrganizationId()).orElse(null),
                                        false)),
                OrganizationTinChange.class);
    }

    @Override
    @Transactional(readOnly = true)
    public TinChangeResponse adminGet(UUID changeId) {
        OrganizationTinChange c = require(changeId);
        return toResponse(c, organizations.findById(c.getOrganizationId()).orElse(null), true);
    }

    @Override
    @Transactional(readOnly = true)
    public long countWaiting() {
        return changes.countByStatus(Status.PENDING);
    }

    @Override
    public TinChangeResponse recheck(UUID changeId) {
        OrganizationTinChange change = require(changeId);
        requirePending(change);
        Organization org = organizations.findById(change.getOrganizationId()).orElse(null);
        look(change, org);
        change.setTinUsedByOther(
                organizations.existsByTinNumberAndIdNot(
                        change.getRequestedTin(), change.getOrganizationId()));
        return toResponse(changes.save(change), org, true);
    }

    @Override
    public TinChangeResponse approve(UUID changeId, String note) {
        OrganizationTinChange change = require(changeId);
        requirePending(change);
        if (organizations.existsByTinNumberAndIdNot(
                change.getRequestedTin(), change.getOrganizationId())) {
            throw new BusinessException("Another company already holds this TIN");
        }
        change.setPreviousTinDocument(
                organizationService.applyApprovedTin(
                        change.getOrganizationId(), change.getRequestedTin()));
        decide(change, Status.APPROVED, note);
        OrganizationTinChange saved = changes.save(change);
        tellRequester(
                saved,
                "Your company's TIN was changed",
                "The TIN is now "
                        + saved.getRequestedTin()
                        + ". Upload the certificate of the new TIN so the company is verified again.");
        return toResponse(
                saved, organizations.findById(saved.getOrganizationId()).orElse(null), true);
    }

    @Override
    public TinChangeResponse reject(UUID changeId, String note) {
        OrganizationTinChange change = require(changeId);
        requirePending(change);
        if (note == null || note.isBlank()) {
            throw new BusinessException("Say why the change is refused: the company reads it");
        }
        decide(change, Status.REJECTED, note);
        OrganizationTinChange saved = changes.save(change);
        tellRequester(
                saved,
                "Your TIN change was not accepted",
                "The company's TIN stays as it was. Reason: " + note.trim());
        return toResponse(
                saved, organizations.findById(saved.getOrganizationId()).orElse(null), true);
    }

    @Override
    public EtradeDocumentsResponse documentsFromEtrade(UUID organizationId) {
        Organization org = requireManaged(organizationId);
        if (org.getTinNumber() == null || org.getTinNumber().isBlank()) {
            throw new BusinessException("Write the company's TIN first");
        }
        // 404 when eTrade has no record, 502 when it cannot be reached: nothing is stored then,
        // and the company uploads its documents by hand as before.
        EtradeBusinessDetails record = etrade.getBusinessDetails(org.getTinNumber(), false);
        boolean nameMatches =
                Boolean.TRUE.equals(EtradeBusinessService.compare(org, record).nameMatches());
        if (!nameMatches && !UserContext.isAdmin()) {
            throw new BusinessException(
                    "eTrade holds this TIN under another name ("
                            + record.businessName()
                            + "). Correct the company's name or TIN, or upload the documents");
        }
        String comment =
                "Record read from eTrade on "
                        + PlatformTime.today()
                        + "; not a certificate. To be checked by an admin.";
        List<String> added = new ArrayList<>();
        if (organizationService.attachGeneratedDocument(
                organizationId,
                "BUSINESS_REGISTRATION",
                new GeneratedPdf(
                        "etrade-registration-" + record.tin() + ".pdf",
                        etradeRecordPdf.write(record, false)),
                comment)) {
            added.add("BUSINESS_REGISTRATION");
        }
        if (record.businesses() != null
                && !record.businesses().isEmpty()
                && organizationService.attachGeneratedDocument(
                        organizationId,
                        "LICENSE",
                        new GeneratedPdf(
                                "etrade-licences-" + record.tin() + ".pdf",
                                etradeRecordPdf.write(record, true)),
                        comment)) {
            added.add("LICENSE");
        }
        log.info("Documents from eTrade for organization {}: {}", organizationId, added);
        return new EtradeDocumentsResponse(added, List.of("VAT_REGISTRATION", "TIN_REGISTRATION"));
    }

    // ---- inside

    /** Asks eTrade for the requested TIN and keeps what it said. Never fails the request. */
    private void look(OrganizationTinChange change, Organization org) {
        change.setEtradeCheckedAt(LocalDateTime.now());
        change.setEtradeBusinessName(null);
        change.setEtradeNameMatches(null);
        change.setEtradeLicenseActive(null);
        change.setEtradeSnapshot(null);
        try {
            Optional<EtradeBusinessDetails> found =
                    etrade.findBusinessDetails(change.getRequestedTin(), false);
            if (found.isEmpty()) {
                change.setEtradeOutcome(EtradeOutcome.NOT_FOUND);
                return;
            }
            EtradeBusinessDetails d = found.get();
            change.setEtradeOutcome(EtradeOutcome.FOUND);
            change.setEtradeBusinessName(d.businessName());
            change.setEtradeLicenseActive(d.hasActiveLicense());
            if (org != null) {
                change.setEtradeNameMatches(EtradeBusinessService.compare(org, d).nameMatches());
            }
            change.setEtradeSnapshot(json.writeValueAsString(d));
        } catch (JsonProcessingException | RuntimeException e) {
            // Down, slow, switched off or unreadable: the request goes to the admins without it.
            log.warn(
                    "eTrade gave no answer for TIN change of organization {}: {}",
                    change.getOrganizationId(),
                    e.getMessage());
            change.setEtradeOutcome(EtradeOutcome.UNAVAILABLE);
        }
    }

    private void decide(OrganizationTinChange change, Status status, String note) {
        change.setStatus(status);
        change.setReviewedAt(LocalDateTime.now());
        change.setReviewedByUserId(UserContext.getCurrentUserIdOrNull());
        change.setReviewNote(note == null || note.isBlank() ? null : note.trim());
        log.info(
                "TIN change {} of organization {}: {} by {}",
                change.getId(),
                change.getOrganizationId(),
                status,
                change.getReviewedByUserId());
    }

    /** A line in the bell of who asked. A failure to write it never undoes the decision. */
    private void tellRequester(OrganizationTinChange change, String title, String message) {
        if (change.getRequestedByUserId() == null) return;
        try {
            notifications.save(
                    Notification.builder()
                            .userId(change.getRequestedByUserId())
                            .title(title)
                            .message(message)
                            .type(Notification.NotificationType.SYSTEM_ALERT)
                            .status(Notification.NotificationStatus.SENT)
                            .actionUrl("/workspace/company")
                            .actorUserId(UserContext.getCurrentUserIdOrNull())
                            .targetType("OrganizationTinChange")
                            .targetId(change.getId())
                            .build());
        } catch (RuntimeException e) {
            log.warn("Could not notify the requester of TIN change {}", change.getId(), e);
        }
    }

    private Organization requireManaged(UUID organizationId) {
        Organization org =
                organizations
                        .findById(organizationId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "Organization", organizationId));
        if (!organizationService.canManage(organizationId)) {
            throw new BusinessException(
                    "Only an admin or the organization's own account can manage its TIN");
        }
        return org;
    }

    private OrganizationTinChange require(UUID id) {
        return changes.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("TIN change", id));
    }

    private static void requirePending(OrganizationTinChange change) {
        if (change.getStatus() != Status.PENDING) {
            throw new BusinessException("This TIN change was already decided");
        }
    }

    private TinChangeResponse toResponse(OrganizationTinChange c, Organization org, boolean full) {
        JsonNode snapshot = null;
        if (full && c.getEtradeSnapshot() != null) {
            try {
                snapshot = json.readTree(c.getEtradeSnapshot());
            } catch (JsonProcessingException e) {
                log.warn("Unreadable eTrade snapshot on TIN change {}", c.getId());
            }
        }
        return TinChangeResponse.builder()
                .id(c.getId())
                .organizationId(c.getOrganizationId())
                .organizationName(org != null ? org.getName() : null)
                .currentTin(c.getCurrentTin())
                .requestedTin(c.getRequestedTin())
                .reason(c.getReason())
                .status(c.getStatus())
                .etradeOutcome(c.getEtradeOutcome())
                .etradeBusinessName(c.getEtradeBusinessName())
                .etradeNameMatches(c.getEtradeNameMatches())
                .etradeLicenseActive(c.getEtradeLicenseActive())
                .etradeCheckedAt(c.getEtradeCheckedAt())
                .etradeSnapshot(snapshot)
                .tinUsedByOther(c.isTinUsedByOther())
                .requestedByName(name(c.getRequestedByUserId()))
                .reviewedByName(name(c.getReviewedByUserId()))
                .reviewedAt(c.getReviewedAt())
                .reviewNote(c.getReviewNote())
                .createdAt(c.getCreatedAt())
                .build();
    }

    private String name(UUID userId) {
        if (userId == null) return null;
        return users.findById(userId)
                .map(
                        u ->
                                ((u.getFirstName() == null ? "" : u.getFirstName())
                                                + " "
                                                + (u.getLastName() == null ? "" : u.getLastName()))
                                        .trim())
                .orElse(null);
    }

    /** A page the server wrote, in the shape the storage service takes uploads in. */
    private record GeneratedPdf(String name, byte[] bytes) implements MultipartFile {
        @Override
        public String getName() {
            return "file";
        }

        @Override
        public String getOriginalFilename() {
            return name;
        }

        @Override
        public String getContentType() {
            return "application/pdf";
        }

        @Override
        public boolean isEmpty() {
            return bytes.length == 0;
        }

        @Override
        public long getSize() {
            return bytes.length;
        }

        @Override
        public byte[] getBytes() {
            return bytes;
        }

        @Override
        public InputStream getInputStream() {
            return new ByteArrayInputStream(bytes);
        }

        @Override
        public void transferTo(File dest) throws IOException {
            java.nio.file.Files.write(dest.toPath(), bytes);
        }
    }
}
