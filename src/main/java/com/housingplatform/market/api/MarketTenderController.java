package com.housingplatform.market.api;

import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.dto.TenderBoardFilters;
import com.housingplatform.market.dto.TenderDtos.*;
import com.housingplatform.market.service.TenderService;
import com.housingplatform.property.api.DocumentFileResponses;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Public tender board and detail. Signed-in viewers also get their eligibility and own bid. */
@RestController
@RequestMapping("/api/v1/market/tenders")
@Tag(name = "Marketplace - Tenders", description = "Public tender board")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
public class MarketTenderController {

    private final TenderService tenders;

    @GetMapping
    public ResponseEntity<Page<TenderResponse>> board(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String region,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Tender.Status status,
            @RequestParam(required = false) UUID organizationId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(
                tenders.board(
                        new TenderBoardFilters(category, region, q, status, organizationId),
                        page,
                        size));
    }

    @GetMapping("/summary")
    public ResponseEntity<TenderSummary> summary() {
        return ResponseEntity.ok(tenders.summary());
    }

    @GetMapping("/{reference}")
    public ResponseEntity<TenderResponse> detail(@PathVariable String reference) {
        return ResponseEntity.ok(tenders.publicDetail(reference));
    }

    @GetMapping("/{id}/documents/{docId}")
    public ResponseEntity<Resource> document(@PathVariable UUID id, @PathVariable UUID docId) {
        return DocumentFileResponses.inline(tenders.document(id, docId));
    }
}
