package com.housingplatform.shared.api;

import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.market.service.TenderService;
import com.housingplatform.property.repository.BuildingRepository;
import com.housingplatform.property.repository.PropertyRepository;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Backs nginx's {@code auth_request} on detail-page URLs: a record that exists answers 204 and the
 * SPA is served; one that does not (deleted, or never existed) answers 403, which nginx turns into
 * a real 410 Gone. Covers properties and buildings ({@code /marketplace/properties/<id>}), company
 * pages ({@code /directory/<category>/<slug>}) and the public marketplace listings and tenders.
 * Search engines then drop the page instead of filing a soft 404 against the SPA shell. Paths this
 * check does not recognise pass (204) so nothing else is affected.
 */
@RestController
@RequestMapping("/api/v1/public/exists")
@Tag(name = "Public existence check", description = "Internal helper for the web server")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
public class PublicExistsController {

    private static final Pattern DETAIL =
            Pattern.compile(
                    "^/(?:am/)?(?:marketplace/)?(properties|buildings|organizations)/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})(?:[/?#].*)?$");

    private static final Pattern MARKET =
            Pattern.compile(
                    "^/(?:am/)?marketplace/(listings|tenders)/([A-Za-z0-9._-]+)(?:[/?#].*)?$");

    /** A company page: {@code /directory/<category>/<slug>}. */
    private static final Pattern COMPANY =
            Pattern.compile(
                    "^/(?:am/)?directory/(developers|banks|insurance|contractors|consultants-and-architects|suppliers|finishing-work|media)/([a-z0-9-]{1,100})(?:[/?#].*)?$");

    private final PropertyRepository properties;
    private final MarketListingService listings;
    private final TenderService tenders;
    private final BuildingRepository buildings;
    private final OrganizationRepository organizations;

    @GetMapping
    @Operation(summary = "204 when the record behind X-Original-URI exists, 403 when it is gone")
    public ResponseEntity<Void> exists(
            @RequestHeader(value = "X-Original-URI", required = false) String originalUri) {
        if (originalUri == null) return ResponseEntity.noContent().build();
        Matcher market = MARKET.matcher(originalUri);
        if (market.matches()) {
            boolean found =
                    "listings".equals(market.group(1))
                            ? listings.existsPublic(market.group(2))
                            : tenders.existsPublic(market.group(2));
            return found ? ResponseEntity.noContent().build() : ResponseEntity.status(403).build();
        }
        Matcher company = COMPANY.matcher(originalUri);
        if (company.matches())
            return organizations.findBySlug(company.group(2)).isPresent()
                    ? ResponseEntity.noContent().build()
                    : ResponseEntity.status(403).build();
        Matcher m = DETAIL.matcher(originalUri);
        if (!m.matches()) return ResponseEntity.noContent().build();
        UUID id;
        try {
            id = UUID.fromString(m.group(2));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(403).build();
        }
        boolean found =
                switch (m.group(1)) {
                    case "properties" -> properties.existsById(id);
                    case "buildings" -> buildings.existsById(id);
                    default -> organizations.existsById(id);
                };
        return found ? ResponseEntity.noContent().build() : ResponseEntity.status(403).build();
    }
}
