package com.housingplatform.property.api;

import com.housingplatform.identity.dto.OrganizationResponse;
import com.housingplatform.identity.service.OrganizationService;
import com.housingplatform.property.dto.ReviewDto;
import com.housingplatform.property.service.ReviewService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The reviews a company received, for its own workspace. The public reads them per record. */
@RestController
@RequestMapping("/api/v1/reviews")
@Tag(name = "Reviews", description = "Reviews a company received")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class ReceivedReviewController {

    private final ReviewService reviewService;
    private final OrganizationService organizationService;

    @GetMapping("/mine")
    @Operation(
            summary = "Reviews of the signed-in user's company and of its properties",
            description = "Newest first. An account with no company gets an empty list.")
    public ResponseEntity<List<ReviewDto>> mine() {
        return ResponseEntity.ok(
                organizationService
                        .getCurrentUserOrganization()
                        .map(OrganizationResponse::getId)
                        .map(reviewService::getReviewsReceivedBy)
                        .orElseGet(List::of));
    }
}
