package com.housingplatform.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import com.housingplatform.identity.dto.SponsoredOrganizationResponse;
import com.housingplatform.identity.service.impl.SponsorshipServiceImpl;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The opening screen of the website and the app shows the logos of the top sponsors only: Exclusive
 * and Platinum (Premium in older records), the highest level first (the owner, 2026-12-23).
 */
class SplashSponsorsTest {

    private static SponsoredOrganizationResponse sponsor(String name, String type, long price) {
        return SponsoredOrganizationResponse.builder()
                .name(name)
                .sponsorshipType(type)
                .basePrice(BigDecimal.valueOf(price))
                .build();
    }

    @Test
    void onlyExclusiveAndPlatinumSponsorsAreOnTheOpeningScreenHighestFirst() {
        SponsorshipServiceImpl service = mock(SponsorshipServiceImpl.class, CALLS_REAL_METHODS);
        // As the full list comes: the highest price first, whatever the level.
        doReturn(
                        List.of(
                                sponsor("Platinum A", "PLATINUM", 900),
                                sponsor("Exclusive", "EXCLUSIVE", 800),
                                sponsor("Gold", "GOLD", 700),
                                sponsor("Platinum B", "PLATINUM", 600),
                                sponsor("Silver", "SILVER", 500),
                                sponsor("Special", "SPECIAL", 400),
                                sponsor("No level", null, 300)))
                .when(service)
                .getActiveSponsoredOrganizations();

        assertThat(service.getSplashOrganizations())
                .extracting(SponsoredOrganizationResponse::getName)
                .containsExactly("Exclusive", "Platinum A", "Platinum B");
    }
}
