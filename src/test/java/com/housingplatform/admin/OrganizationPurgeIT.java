package com.housingplatform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.admin.dto.OrganizationPurgeDtos.Preview;
import com.housingplatform.admin.service.ConfirmedSponsorSeedService;
import com.housingplatform.admin.service.OrganizationPurgeService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.service.MarketSampleDataService;
import com.housingplatform.reservation.domain.Booth;
import com.housingplatform.reservation.repository.BoothRepository;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Deleting an organization removes everything linked to it, and nothing that is not. */
class OrganizationPurgeIT extends BaseIntegrationTest {

    @Autowired OrganizationPurgeService purge;
    @Autowired MarketSampleDataService sample;
    @Autowired ConfirmedSponsorSeedService confirmed;
    @Autowired OrganizationRepository organizations;
    @Autowired MarketListingRepository listings;
    @Autowired SponsorshipRepository packages;
    @Autowired BoothRepository booths;
    @Autowired SponsorshipReservationRepository reservations;

    @Test
    void deletesASampleSellerWithItsListingsOrdersQuotesAndBidsAndLeavesTheRest() {
        sample.seed();
        Organization derba =
                organizations.findByRegistrationNumber("SAMPLE-MKT-DERBA").orElseThrow();
        Organization other =
                organizations.findAll().stream()
                        .filter(
                                o ->
                                        o.getRegistrationNumber() != null
                                                && o.getRegistrationNumber()
                                                        .startsWith("SAMPLE-MKT-"))
                        .filter(o -> !o.getId().equals(derba.getId()))
                        .findFirst()
                        .orElseThrow();
        long otherListings =
                listings.findByOrganizationIdOrderByUpdatedAtDesc(other.getId()).size();
        assertThat(listings.findByOrganizationIdOrderByUpdatedAtDesc(derba.getId())).isNotEmpty();

        Preview pv = purge.preview(derba.getId());
        assertThat(pv.affected()).extracting(a -> a.table()).contains("market_listings");

        assertThatThrownBy(() -> purge.purge(derba.getId(), "wrong name"))
                .isInstanceOf(BusinessException.class);
        assertThat(organizations.findById(derba.getId())).isPresent();

        var r = purge.purge(derba.getId(), derba.getName());
        assertThat(r.rowsDeleted()).isGreaterThan(5);
        assertThat(organizations.findById(derba.getId())).isEmpty();
        assertThat(listings.findByOrganizationIdOrderByUpdatedAtDesc(derba.getId())).isEmpty();
        assertThat(organizations.findById(other.getId())).isPresent();
        assertThat(listings.findByOrganizationIdOrderByUpdatedAtDesc(other.getId()))
                .hasSize((int) otherListings);
    }

    @Test
    void deletingASponsorRemovesItsReservationAndReleasesItsBooths() {
        for (var t :
                List.of(
                        Sponsorship.SponsorshipType.PLATINUM,
                        Sponsorship.SponsorshipType.GOLD,
                        Sponsorship.SponsorshipType.SILVER)) {
            if (packages.findAll().stream()
                    .noneMatch(
                            s ->
                                    s.getType() == t
                                            && s.getStatus() == Sponsorship.SponsorshipStatus.ACTIVE
                                            && s.getPartnerRole()
                                                    == Sponsorship.PartnerRole.SPONSOR)) {
                packages.save(
                        Sponsorship.builder()
                                .name("Purge IT " + t + System.nanoTime())
                                .type(t)
                                .basePrice(new BigDecimal("1000000"))
                                .status(Sponsorship.SponsorshipStatus.ACTIVE)
                                .build());
            }
        }
        for (String code :
                List.of(
                        "C101", "C102", "C103", "C104", "C105", "C106", "C107", "C108", "C109",
                        "B107", "B108", "B109", "A101", "A102", "A106", "A108", "D101", "D102",
                        "A105")) {
            if (!booths.findByCodeInIgnoreCase(List.of(code)).isEmpty()) continue;
            Booth b = new Booth();
            b.setCode(code);
            b.setBlock(code.substring(0, 1));
            b.setMapCol(Integer.parseInt(code.substring(1)));
            b.setMapRow(code.charAt(0));
            b.setBoothType(Booth.Type.STANDARD);
            b.setSizeSqm(9);
            b.setPriceEtb(new BigDecimal("250000"));
            b.setStatus(Booth.Status.AVAILABLE);
            booths.saveAndFlush(b);
        }
        confirmed.apply();
        Organization merit =
                organizations.findByRegistrationNumber("CONFIRMED-merit-properties").orElseThrow();
        Booth c101 = booths.findByCodeInIgnoreCase(List.of("C101")).get(0);
        assertThat(c101.getReservation()).isNotNull();
        long reservationsBefore = reservations.count();

        var r = purge.purge(merit.getId(), merit.getName());

        assertThat(organizations.findById(merit.getId())).isEmpty();
        assertThat(reservations.count()).isEqualTo(reservationsBefore - 1);
        Booth after = booths.findByCodeInIgnoreCase(List.of("C101")).get(0);
        assertThat(after.getReservation()).isNull();
        assertThat(after.getStatus()).isEqualTo(Booth.Status.AVAILABLE);
        // The other sponsors are untouched.
        assertThat(organizations.findByRegistrationNumber("CONFIRMED-elfro")).isPresent();
    }

    @Autowired com.housingplatform.identity.repository.UserRepository users;
    @Autowired com.housingplatform.market.repository.QuoteRequestRepository quoteRequests;

    private com.housingplatform.identity.domain.User user(
            String email,
            Organization org,
            com.housingplatform.identity.domain.User.UserRole role) {
        return users.saveAndFlush(
                com.housingplatform.identity.domain.User.builder()
                        .email(email)
                        .passwordHash("$2a$10$hash")
                        .firstName("Purge")
                        .lastName("Test")
                        .status(com.housingplatform.identity.domain.User.UserStatus.ACTIVE)
                        .emailVerified(true)
                        .roles(new java.util.HashSet<>(java.util.Set.of(role)))
                        .organization(org)
                        .build());
    }

    @Test
    void theOrganizationsAccountsAreDeletedWithWhatTheyAskedForButAnAdministratorIsOnlyDetached() {
        sample.seed();
        Organization test =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Purge Test Builders")
                                .registrationNumber("PURGE-TEST-1")
                                .type(Organization.OrganizationType.CONTRACTOR)
                                .status(Organization.OrganizationStatus.PENDING_APPROVAL)
                                .build());
        var member =
                user(
                        "purge.member@example.com",
                        test,
                        com.housingplatform.identity.domain.User.UserRole.SUPPLIER);
        var admin =
                user(
                        "purge.admin@example.com",
                        test,
                        com.housingplatform.identity.domain.User.UserRole.ADMIN);
        // The member, as a buyer, asked another seller for a quote.
        var listing = listings.findAll().get(0);
        Organization seller = listing.getOrganization();
        quoteRequests.saveAndFlush(
                com.housingplatform.market.domain.QuoteRequest.builder()
                        .listing(listing)
                        .seller(seller)
                        .buyerUserId(member.getId())
                        .message("From the test account")
                        .build());
        long quotesBefore = quoteRequests.count();

        var pv = purge.preview(test.getId());
        assertThat(pv.blocked()).isFalse();
        assertThat(pv.affected()).extracting(a -> a.table()).contains("users", "quote_requests");

        var r = purge.purge(test.getId(), "Purge Test Builders");

        assertThat(users.findById(member.getId())).isEmpty();
        assertThat(quoteRequests.count()).isEqualTo(quotesBefore - 1);
        var keptAdmin = users.findById(admin.getId()).orElseThrow();
        assertThat(keptAdmin.getOrganization()).isNull();
        assertThat(r.rowsUnlinked()).isGreaterThanOrEqualTo(1);
        // The seller the member wrote to is untouched.
        assertThat(organizations.findById(seller.getId())).isPresent();
        assertThat(listings.findById(listing.getId())).isPresent();
    }

    @Test
    void theOrganizerCannotBeDeleted() {
        Organization dt =
                organizations.findAll().stream()
                        .filter(o -> o.getName().equalsIgnoreCase("Dream Teams Trading PLC"))
                        .findFirst()
                        .orElse(null);
        if (dt == null) return;
        assertThat(purge.preview(dt.getId()).blocked()).isTrue();
        assertThatThrownBy(() -> purge.purge(dt.getId(), dt.getName()))
                .isInstanceOf(BusinessException.class);
    }
}
