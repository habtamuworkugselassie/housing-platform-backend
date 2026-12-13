package com.housingplatform.market;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.construction.repository.BillOfQuantitiesRepository;
import com.housingplatform.construction.repository.ConstructionProjectRepository;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.dto.ListingSearchFilters;
import com.housingplatform.market.dto.MarketDtos.ListingResponse;
import com.housingplatform.market.dto.SampleDataSummary;
import com.housingplatform.market.dto.SampleDeveloperSummary;
import com.housingplatform.market.dto.TenderBoardFilters;
import com.housingplatform.market.dto.TenderDtos.TenderResponse;
import com.housingplatform.market.repository.ProductOrderRepository;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.market.service.MarketSampleDataService;
import com.housingplatform.market.service.TenderService;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;

/** The admin "Add sample data" action seeds a coherent demo and can be removed again. */
class MarketSampleDataIT extends BaseIntegrationTest {

    @Autowired MarketSampleDataService sample;
    @Autowired MarketListingService listings;
    @Autowired TenderService tenders;
    @Autowired OrganizationRepository organizations;
    @Autowired ConstructionProjectRepository projects;
    @Autowired BillOfQuantitiesRepository boqs;
    @Autowired ProductOrderRepository orders;

    @Autowired com.housingplatform.market.repository.QuoteRequestRepository quoteRequests;
    @Autowired com.housingplatform.market.repository.MarketListingRepository marketListings;

    @Test
    void removingSampleDataKeepsWhatRealCustomersSubmittedAndRealOrganizations() {
        // A real organization (even a pending one) is not sample data.
        Organization pending =
                organizations.save(
                        Organization.builder()
                                .name("Real Pending Builders")
                                .registrationNumber("REAL-PENDING-1")
                                .type(Organization.OrganizationType.CONTRACTOR)
                                .status(Organization.OrganizationStatus.PENDING_APPROVAL)
                                .build());
        sample.seed();
        // A real customer asks a sample seller for a quote.
        var listing =
                marketListings.findAll().stream()
                        .filter(l -> l.getOrganization().getRegistrationNumber() != null)
                        .filter(
                                l ->
                                        l.getOrganization()
                                                .getRegistrationNumber()
                                                .startsWith("SAMPLE-MKT-"))
                        .findFirst()
                        .orElseThrow();
        String keptName = listing.getOrganization().getName();
        quoteRequests.saveAndFlush(
                com.housingplatform.market.domain.QuoteRequest.builder()
                        .listing(listing)
                        .seller(listing.getOrganization())
                        .buyerUserId(java.util.UUID.randomUUID())
                        .message("Real customer enquiry")
                        .build());

        var preview = sample.preview();
        assertThat(preview.kept()).extracting(k -> k.name()).contains(keptName);

        sample.remove();

        assertThat(organizations.findById(pending.getId())).isPresent();
        assertThat(quoteRequests.count()).isEqualTo(1);
        assertThat(
                        organizations.findAll().stream()
                                .filter(o -> o.getName().equals(keptName))
                                .count())
                .isEqualTo(1);
    }

    @Test
    void seedsListingsQuotesOrdersAndTendersThenRemovesThem() {
        long orgsBefore = organizations.count();
        SampleDataSummary s = sample.seed();
        assertThat(s.listings()).isGreaterThanOrEqualTo(20);
        assertThat(sample.present()).isTrue();

        Page<ListingResponse> products =
                listings.search(
                        new ListingSearchFilters(
                                MarketCategory.Kind.PRODUCT,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                Map.of(),
                                null),
                        0,
                        50);
        assertThat(products.getTotalElements()).isGreaterThanOrEqualTo(15);
        assertThat(products.getContent())
                .allSatisfy(
                        l -> {
                            assertThat(l.getImages()).isNotEmpty();
                            assertThat(l.getSeller().isSample()).isTrue();
                        });
        Page<ListingResponse> cement =
                listings.search(
                        new ListingSearchFilters(
                                null,
                                "materials-cement",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                Map.of("grade", "42.5N"),
                                null),
                        0,
                        50);
        assertThat(cement.getTotalElements()).isEqualTo(1);
        assertThat(listings.priceHistory(products.getContent().get(0).getId())).isNotEmpty();

        Page<TenderResponse> board =
                tenders.board(new TenderBoardFilters(null, null, null, null), 0, 10);
        assertThat(board.getContent())
                .extracting(TenderResponse::getStatus)
                .containsExactlyInAnyOrder(Tender.Status.OPEN, Tender.Status.AWARDED);
        TenderResponse open =
                board.getContent().stream()
                        .filter(t -> t.getStatus() == Tender.Status.OPEN)
                        .findFirst()
                        .orElseThrow();
        assertThat(open.getInvitationCount())
                .isGreaterThanOrEqualTo(2); // both sample contractors list structural works
        assertThat(open.getBidCount())
                .isZero(); // sealed: the public count hides bids until opening
        TenderResponse awarded =
                board.getContent().stream()
                        .filter(t -> t.getStatus() == Tender.Status.AWARDED)
                        .findFirst()
                        .orElseThrow();
        assertThat(awarded.getAwardedTo()).isEqualTo("Gamma Finishing");

        SampleDataSummary removed = sample.remove();
        assertThat(removed.organizations()).isEqualTo(s.organizations());
        assertThat(sample.present()).isFalse();
        assertThat(organizations.count()).isEqualTo(orgsBefore);
        assertThat(
                        tenders.board(new TenderBoardFilters(null, null, null, null), 0, 10)
                                .getTotalElements())
                .isZero();
        assertThat(
                        listings.search(
                                        new ListingSearchFilters(
                                                null, null, null, null, null, null, null, null,
                                                null, Map.of(), null),
                                        0,
                                        5)
                                .getTotalElements())
                .isZero();
    }

    @Test
    void developerDemoGivesDreamTeamsProjectsBillsAndSupplierOrdersAndRemovesCleanly() {
        sample.seed();
        Organization dev =
                organizations.save(
                        Organization.builder()
                                .name("Dream Teams Trading PLC")
                                .registrationNumber("DTT-" + java.util.UUID.randomUUID())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        assertThat(sample.developerDemoPresent()).isFalse();

        SampleDeveloperSummary d = sample.seedDeveloper();
        assertThat(d.projects()).isEqualTo(2);
        assertThat(sample.developerDemoPresent()).isTrue();
        var mine =
                projects.findAll().stream()
                        .filter(p -> dev.getId().equals(p.getRealEstateCompanyId()))
                        .toList();
        assertThat(mine).hasSize(2);
        var ayat =
                mine.stream().filter(p -> p.getName().startsWith("Ayat")).findFirst().orElseThrow();
        assertThat(boqs.findByProjectId(ayat.getId()))
                .singleElement()
                .satisfies(
                        b ->
                                assertThat(b.getItems())
                                        .hasSize(4)
                                        .allSatisfy(i -> assertThat(i.getListingId()).isNotNull()));
        assertThat(orders.findByProjectIdOrderByCreatedAtDesc(ayat.getId()))
                .hasSize(3)
                .allSatisfy(o -> assertThat(o.getItems().get(0).getBoqItemId()).isNotNull());
        org.assertj.core.api.Assertions.assertThatThrownBy(sample::seedDeveloper)
                .hasMessageContaining("already present");

        sample.remove();
        assertThat(
                        projects.findAll().stream()
                                .filter(p -> dev.getId().equals(p.getRealEstateCompanyId())))
                .isEmpty();
        assertThat(boqs.findByProjectId(ayat.getId())).isEmpty();
        assertThat(orders.findByProjectIdOrderByCreatedAtDesc(ayat.getId())).isEmpty();
        organizations.delete(dev);
    }
}
