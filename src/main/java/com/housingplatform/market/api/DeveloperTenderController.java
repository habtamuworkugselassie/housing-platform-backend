package com.housingplatform.market.api;

import com.housingplatform.market.dto.MarketOrderDtos;
import com.housingplatform.market.dto.TenderDtos.*;
import com.housingplatform.market.service.TenderService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Developer console: post tenders, invite bidders, answer questions, evaluate and award. */
@RestController
@RequestMapping("/api/v1/developer/tenders")
@Tag(name = "Marketplace - Developer tenders")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class DeveloperTenderController {

    private final TenderService tenders;

    @GetMapping
    public ResponseEntity<List<TenderResponse>> mine() {
        return ResponseEntity.ok(tenders.mine());
    }

    @GetMapping("/{id}")
    public ResponseEntity<TenderResponse> one(@PathVariable UUID id) {
        return ResponseEntity.ok(tenders.mineOne(id));
    }

    @PostMapping
    public ResponseEntity<TenderResponse> create(@Valid @RequestBody TenderRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(tenders.create(body));
    }

    @PutMapping("/{id}")
    public ResponseEntity<TenderResponse> update(
            @PathVariable UUID id, @Valid @RequestBody TenderRequest body) {
        return ResponseEntity.ok(tenders.update(id, body));
    }

    @PostMapping("/{id}/publish")
    @Operation(summary = "Publish: opens for bids and auto-invites eligible organizations")
    public ResponseEntity<TenderResponse> publish(@PathVariable UUID id) {
        return ResponseEntity.ok(tenders.publish(id));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<TenderResponse> cancel(
            @PathVariable UUID id,
            @RequestBody(required = false) MarketOrderDtos.ReasonRequest body) {
        return ResponseEntity.ok(tenders.cancel(id, body == null ? null : body.getReason()));
    }

    @PostMapping("/{id}/close")
    @Operation(summary = "Close submissions now")
    public ResponseEntity<TenderResponse> close(@PathVariable UUID id) {
        return ResponseEntity.ok(tenders.close(id));
    }

    @PostMapping("/{id}/reopen")
    @Operation(
            summary = "Take bids again until a new deadline (not once bids were opened and read)")
    public ResponseEntity<TenderResponse> reopen(
            @PathVariable UUID id, @Valid @RequestBody ReopenRequest body) {
        return ResponseEntity.ok(
                tenders.reopen(id, body.getSubmissionDeadline(), body.getOpeningAt()));
    }

    @PostMapping("/{id}/invite")
    public ResponseEntity<TenderResponse> invite(
            @PathVariable UUID id, @Valid @RequestBody InviteRequest body) {
        return ResponseEntity.ok(tenders.invite(id, body.getOrganizationIds()));
    }

    @GetMapping("/{id}/invitations")
    public ResponseEntity<List<InvitationResponse>> invitations(@PathVariable UUID id) {
        return ResponseEntity.ok(tenders.invitationsOf(id));
    }

    @PostMapping("/{id}/questions/{questionId}/answer")
    public ResponseEntity<TenderResponse> answer(
            @PathVariable UUID id,
            @PathVariable UUID questionId,
            @Valid @RequestBody AnswerRequest body) {
        return ResponseEntity.ok(
                tenders.answer(
                        id,
                        questionId,
                        body.getAnswer(),
                        body.getPublish() == null || body.getPublish()));
    }

    @PostMapping(value = "/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<TenderResponse> documents(
            @PathVariable UUID id,
            @RequestPart("files") List<MultipartFile> files,
            @RequestParam(required = false) List<String> captions) {
        return ResponseEntity.ok(tenders.addDocuments(id, files, captions));
    }

    @DeleteMapping("/{id}/documents/{docId}")
    public ResponseEntity<TenderResponse> removeDocument(
            @PathVariable UUID id, @PathVariable UUID docId) {
        return ResponseEntity.ok(tenders.removeDocument(id, docId));
    }

    @GetMapping("/{id}/bids")
    @Operation(summary = "Bids; amounts and details are withheld until the opening time")
    public ResponseEntity<List<BidResponse>> bids(@PathVariable UUID id) {
        return ResponseEntity.ok(tenders.bidsOf(id));
    }

    @PostMapping("/{id}/bids/{bidId}/score")
    public ResponseEntity<BidResponse> score(
            @PathVariable UUID id, @PathVariable UUID bidId, @RequestBody ScoreRequest body) {
        return ResponseEntity.ok(tenders.score(id, bidId, body));
    }

    @PostMapping("/{id}/bids/{bidId}/shortlist")
    public ResponseEntity<BidResponse> shortlist(
            @PathVariable UUID id,
            @PathVariable UUID bidId,
            @RequestParam(defaultValue = "true") boolean value) {
        return ResponseEntity.ok(tenders.shortlist(id, bidId, value));
    }

    @PostMapping("/{id}/bids/{bidId}/reject")
    public ResponseEntity<BidResponse> reject(
            @PathVariable UUID id,
            @PathVariable UUID bidId,
            @RequestBody(required = false) MarketOrderDtos.ReasonRequest body) {
        return ResponseEntity.ok(
                tenders.rejectBid(id, bidId, body == null ? null : body.getReason()));
    }

    @PostMapping("/{id}/award")
    public ResponseEntity<TenderResponse> award(
            @PathVariable UUID id, @Valid @RequestBody AwardRequest body) {
        return ResponseEntity.ok(tenders.award(id, body));
    }
}
