package com.housingplatform.market;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.domain.SponsorshipApplication;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Fixtures shared by the marketplace integration tests. */
final class MarketTestSupport {
    private MarketTestSupport() {}

    /** Gives the organization a sponsorship running today, which lets it publish without review. */
    static void sponsor(
            SponsorshipRepository sponsorships,
            SponsorshipApplicationRepository applications,
            Organization org) {
        Sponsorship s =
                sponsorships.save(
                        Sponsorship.builder()
                                .name("Gold " + UUID.randomUUID())
                                .type(Sponsorship.SponsorshipType.GOLD)
                                .basePrice(new BigDecimal("100000"))
                                .build());
        applications.save(
                SponsorshipApplication.builder()
                        .sponsorship(s)
                        .organization(org)
                        .status(SponsorshipApplication.ApplicationStatus.APPROVED)
                        .startDate(LocalDateTime.now().minusDays(1))
                        .endDate(LocalDateTime.now().plusDays(30))
                        .build());
    }
}
