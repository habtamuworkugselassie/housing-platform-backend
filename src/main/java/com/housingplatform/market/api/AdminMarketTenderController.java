package com.housingplatform.market.api;

import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.dto.MarketOrderDtos.ReasonRequest;
import com.housingplatform.market.dto.TenderDtos.*;
import com.housingplatform.market.service.TenderService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Admin oversight of tenders: list every tender (any visibility), read bids, cancel. */
@RestController
@RequestMapping("/api/v1/admin/market/tenders")
@Tag(name = "Admin - Marketplace tenders")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminMarketTenderController {

    private final TenderService tenders;

    @GetMapping
    public ResponseEntity<Page<TenderResponse>> list(
            @RequestParam(required = false) Tender.Status status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(tenders.adminList(status, q, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TenderResponse> one(@PathVariable UUID id) {
        return ResponseEntity.ok(tenders.toResponse(tenders.load(id), true));
    }

    @GetMapping("/{id}/bids")
    public ResponseEntity<List<BidResponse>> bids(@PathVariable UUID id) {
        return ResponseEntity.ok(tenders.bidsOf(id));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<TenderResponse> cancel(
            @PathVariable UUID id, @RequestBody(required = false) ReasonRequest body) {
        return ResponseEntity.ok(tenders.cancel(id, body == null ? null : body.getReason()));
    }
}
