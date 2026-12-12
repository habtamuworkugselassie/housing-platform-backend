package com.housingplatform.market.api;

import com.housingplatform.market.dto.TenderDtos.*;
import com.housingplatform.market.service.TenderBidService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Bidder console: invited tenders, drafts, submissions, questions and auto-invite preferences. */
@RestController
@RequestMapping("/api/v1/bids")
@Tag(name = "Marketplace - Bids")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class BidController {

    private final TenderBidService service;

    @GetMapping("/invitations")
    public ResponseEntity<List<TenderResponse>> invitations() {
        return ResponseEntity.ok(service.invited());
    }

    @GetMapping("/mine")
    public ResponseEntity<List<BidResponse>> mine() {
        return ResponseEntity.ok(service.myBids());
    }

    @PostMapping("/tenders/{tenderId}/decline")
    public ResponseEntity<TenderResponse> decline(@PathVariable UUID tenderId) {
        return ResponseEntity.ok(service.decline(tenderId));
    }

    @GetMapping("/tenders/{tenderId}/draft")
    public ResponseEntity<BidResponse> draft(@PathVariable UUID tenderId) {
        return ResponseEntity.ok(service.draft(tenderId));
    }

    @PutMapping("/tenders/{tenderId}/draft")
    public ResponseEntity<BidResponse> saveDraft(
            @PathVariable UUID tenderId, @RequestBody BidRequest body) {
        return ResponseEntity.ok(service.saveDraft(tenderId, body));
    }

    @PostMapping("/tenders/{tenderId}/submit")
    public ResponseEntity<BidResponse> submit(
            @PathVariable UUID tenderId, @RequestBody(required = false) BidRequest body) {
        return ResponseEntity.ok(service.submit(tenderId, body));
    }

    @PostMapping("/tenders/{tenderId}/withdraw")
    public ResponseEntity<BidResponse> withdraw(@PathVariable UUID tenderId) {
        return ResponseEntity.ok(service.withdraw(tenderId));
    }

    @PostMapping("/tenders/{tenderId}/questions")
    public ResponseEntity<TenderResponse> ask(
            @PathVariable UUID tenderId, @Valid @RequestBody QuestionRequest body) {
        return ResponseEntity.ok(service.ask(tenderId, body.getQuestion()));
    }

    @GetMapping("/settings")
    public ResponseEntity<PrefsResponse> prefs() {
        return ResponseEntity.ok(service.prefs());
    }

    @PutMapping("/settings")
    public ResponseEntity<PrefsResponse> savePrefs(@RequestBody PrefsRequest body) {
        return ResponseEntity.ok(service.savePrefs(body));
    }
}
