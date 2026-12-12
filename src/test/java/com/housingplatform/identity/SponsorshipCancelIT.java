package com.housingplatform.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.construction.ConstructionTestAuth;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.domain.SponsorshipApplication;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.identity.service.SponsorshipService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class SponsorshipCancelIT extends BaseIntegrationTest {
    @Autowired SponsorshipService service;
    @Autowired SponsorshipRepository sponsorships;
    @Autowired SponsorshipApplicationRepository applications;
    @Autowired OrganizationRepository organizations;

    @AfterEach
    void clear() {
        ConstructionTestAuth.clear();
    }

    @Test
    void adminCancelsAnApprovedApplicationOfAnyOrganization() {
        Organization org =
                organizations.save(
                        Organization.builder()
                                .name("Dream")
                                .registrationNumber("R-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        Sponsorship s =
                sponsorships.save(
                        Sponsorship.builder()
                                .name("Excl " + UUID.randomUUID())
                                .type(Sponsorship.SponsorshipType.EXCLUSIVE)
                                .basePrice(new BigDecimal("1"))
                                .build());
        SponsorshipApplication a =
                applications.save(
                        SponsorshipApplication.builder()
                                .sponsorship(s)
                                .organization(org)
                                .status(SponsorshipApplication.ApplicationStatus.APPROVED)
                                .startDate(LocalDateTime.now().minusDays(1))
                                .endDate(LocalDateTime.now().plusDays(30))
                                .build());
        ConstructionTestAuth.signIn(UUID.randomUUID(), null, "admin super_admin");
        service.cancelApplication(a.getId());
        assertThat(applications.findById(a.getId()).orElseThrow().getStatus())
                .isEqualTo(SponsorshipApplication.ApplicationStatus.CANCELLED);
    }
}
