package com.housingplatform.exhibition.api;

import com.housingplatform.exhibition.dto.CohostRequestResponse;
import com.housingplatform.exhibition.dto.LiveBroadcastResponse;
import com.housingplatform.exhibition.dto.LiveGoLiveRequest;
import com.housingplatform.exhibition.dto.LiveReportRequest;
import com.housingplatform.exhibition.dto.LiveTokenResponse;
import com.housingplatform.exhibition.service.LiveBroadcastService;
import com.housingplatform.exhibition.service.LiveReportService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Public + broadcaster live-broadcast endpoints (gated by approval, not by URL security). */
@RestController
@RequestMapping("/api/v1/exhibition/live")
@Tag(name = "Exhibition", description = "Live broadcasting (public)")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
public class LiveBroadcastController {

    /** Proof of ownership for visitor streams; see {@code LiveBroadcastResponse#manageKey}. */
    static final String KEY_HEADER = "X-Broadcast-Key";

    private final LiveBroadcastService service;
    private final LiveReportService reportService;

    @PostMapping("/request")
    @Operation(
            summary = "Request to go live",
            description =
                    "Creates a pending request. A publish token is issued only after an organizer approves.")
    public ResponseEntity<LiveBroadcastResponse> requestGoLive(
            @Valid @RequestBody LiveGoLiveRequest request, HttpServletRequest http) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.requestGoLive(request, clientIp(http)));
    }

    @GetMapping
    @Operation(
            summary = "List live broadcasts",
            description = "Public wall of currently-live streams.")
    public ResponseEntity<List<LiveBroadcastResponse>> listLive() {
        return ResponseEntity.ok(service.listLive());
    }

    @GetMapping("/replays")
    @Operation(
            summary = "List broadcast replays",
            description = "Recently-ended broadcasts that produced a recording (watch again).")
    public ResponseEntity<List<LiveBroadcastResponse>> listReplays() {
        return ResponseEntity.ok(service.listReplays());
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Get a broadcast's public status",
            description = "Used to poll for approval.")
    public ResponseEntity<LiveBroadcastResponse> get(@PathVariable UUID id) {
        return ResponseEntity.ok(service.get(id));
    }

    @GetMapping("/{id}/publish-token")
    @Operation(
            summary = "Broadcaster publish token",
            description = "Only when the request is approved.")
    public ResponseEntity<LiveTokenResponse> publishToken(
            @PathVariable UUID id,
            @RequestHeader(name = KEY_HEADER, required = false) String manageKey) {
        return ResponseEntity.ok(service.publishToken(id, manageKey));
    }

    @GetMapping("/{id}/viewer-token")
    @Operation(summary = "Viewer token", description = "Subscribe-only token for a live broadcast.")
    public ResponseEntity<LiveTokenResponse> viewerToken(
            @PathVariable UUID id, @RequestParam(name = "name", required = false) String name) {
        return ResponseEntity.ok(service.viewerToken(id, name));
    }

    @PostMapping("/{id}/recording/start")
    @Operation(
            summary = "Start recording (broadcaster)",
            description =
                    "Records the broadcaster's own audio+video to MP4 (TrackComposite egress). Called by the"
                            + " client once it has published. No-op when recording is disabled or already running.")
    public ResponseEntity<LiveBroadcastResponse> startRecording(
            @PathVariable UUID id,
            @RequestParam(name = "audioTrackId", required = false) String audioTrackId,
            @RequestParam(name = "videoTrackId", required = false) String videoTrackId,
            @RequestHeader(name = KEY_HEADER, required = false) String manageKey) {
        return ResponseEntity.ok(service.startRecording(id, audioTrackId, videoTrackId, manageKey));
    }

    @PostMapping("/{id}/end")
    @Operation(
            summary = "Broadcaster ends their stream",
            description =
                    "Stops recording + simulcast, closes the room and marks it ENDED. Called on Stop"
                            + " broadcasting or when the broadcaster's tab closes (sendBeacon). Idempotent.")
    public ResponseEntity<LiveBroadcastResponse> end(
            @PathVariable UUID id,
            @RequestHeader(name = KEY_HEADER, required = false) String manageKey,
            // sendBeacon cannot set headers, so the unload path passes the key as a query
            // parameter.
            @RequestParam(name = "key", required = false) String manageKeyParam) {
        return ResponseEntity.ok(
                service.endByBroadcaster(id, manageKey != null ? manageKey : manageKeyParam));
    }

    @PostMapping("/{id}/report")
    @Operation(
            summary = "Report a broadcast",
            description =
                    "Anyone watching can report a live broadcast or a replay as objectionable. Admins review it.")
    public ResponseEntity<Void> report(
            @PathVariable UUID id,
            @Valid @RequestBody LiveReportRequest request,
            HttpServletRequest http) {
        reportService.report(id, request, clientIp(http));
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    // --- Co-hosting: approved viewers publish into the live room ----------------

    @PostMapping("/{id}/cohost/request")
    @Operation(
            summary = "Ask to co-host",
            description = "Viewer requests to publish into a live room.")
    public ResponseEntity<CohostRequestResponse> requestCohost(
            @PathVariable UUID id, @RequestParam(name = "name", required = false) String name) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.requestCohost(id, name));
    }

    @GetMapping("/{id}/cohost/requests")
    @Operation(
            summary = "Pending co-host requests",
            description = "Broadcaster's moderation queue.")
    public ResponseEntity<List<CohostRequestResponse>> listCohostRequests(
            @PathVariable UUID id,
            @RequestHeader(name = KEY_HEADER, required = false) String manageKey) {
        return ResponseEntity.ok(service.listPendingCohosts(id, manageKey));
    }

    @PostMapping("/{id}/cohost/{requestId}/approve")
    @Operation(
            summary = "Approve a co-host",
            description = "Broadcaster admits a viewer to publish.")
    public ResponseEntity<CohostRequestResponse> approveCohost(
            @PathVariable UUID id,
            @PathVariable UUID requestId,
            @RequestHeader(name = KEY_HEADER, required = false) String manageKey) {
        return ResponseEntity.ok(service.decideCohost(id, requestId, true, manageKey));
    }

    @PostMapping("/{id}/cohost/{requestId}/deny")
    @Operation(summary = "Deny a co-host", description = "Broadcaster rejects a join request.")
    public ResponseEntity<CohostRequestResponse> denyCohost(
            @PathVariable UUID id,
            @PathVariable UUID requestId,
            @RequestHeader(name = KEY_HEADER, required = false) String manageKey) {
        return ResponseEntity.ok(service.decideCohost(id, requestId, false, manageKey));
    }

    @GetMapping("/{id}/cohost/{requestId}/token")
    @Operation(
            summary = "Co-host publish token",
            description = "Issued once the request is APPROVED; the viewer polls this endpoint.")
    public ResponseEntity<LiveTokenResponse> cohostToken(
            @PathVariable UUID id, @PathVariable UUID requestId) {
        return ResponseEntity.ok(service.cohostToken(id, requestId));
    }

    private static String clientIp(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}
