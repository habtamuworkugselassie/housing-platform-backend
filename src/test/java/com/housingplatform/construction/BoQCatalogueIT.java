package com.housingplatform.construction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.dto.BillOfQuantitiesRequest;
import com.housingplatform.construction.dto.BillOfQuantitiesResponse;
import com.housingplatform.construction.dto.BoQItemRequest;
import com.housingplatform.construction.dto.BoQItemResponse;
import com.housingplatform.construction.repository.ConstructionProjectRepository;
import com.housingplatform.construction.service.BillOfQuantitiesService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** A bill-of-quantities line priced from the marketplace catalogue. */
class BoQCatalogueIT extends BaseIntegrationTest {

    @Autowired BillOfQuantitiesService boqs;
    @Autowired ConstructionProjectRepository projects;
    @Autowired OrganizationRepository organizations;
    @Autowired MarketCategoryService categories;
    @Autowired MarketListingRepository listings;

    private ConstructionProject project;
    private MarketListing cement;

    @BeforeEach
    void setUp() {
        categories.seedIfMissing();
        Organization developer =
                organizations.save(
                        Organization.builder()
                                .name("Ayat Real Estate")
                                .registrationNumber("REG-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        Organization supplier =
                organizations.save(
                        Organization.builder()
                                .name("Derba Distributors")
                                .registrationNumber("REG-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.SUPPLIER)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        MarketCategory cat = categories.loadBySlug("materials-cement");
        cement =
                listings.save(
                        MarketListing.builder()
                                .organization(supplier)
                                .category(cat)
                                .kind(cat.getKind())
                                .title("Derba OPC 42.5N")
                                .slug("derba-opc-" + UUID.randomUUID())
                                .priceModel(MarketListing.PriceModel.PER_UNIT)
                                .unitPrice(new BigDecimal("1000.00"))
                                .vatInclusive(false)
                                .unit("bag")
                                .status(MarketListing.Status.PUBLISHED)
                                .build());
        project =
                projects.save(
                        ConstructionProject.builder()
                                .name("Ayat Phase 3")
                                .realEstateCompanyId(developer.getId())
                                .status(ConstructionProject.ProjectStatus.PLANNING)
                                .type(ConstructionProject.ProjectType.NEW_CONSTRUCTION)
                                .currency(Currency.ETB)
                                .build());
        ConstructionTestAuth.signIn(UUID.randomUUID(), developer.getId(), "realtor");
    }

    @AfterEach
    void tearDown() {
        ConstructionTestAuth.clear();
    }

    private BillOfQuantitiesRequest request(BoQItemRequest... items) {
        BillOfQuantitiesRequest r = new BillOfQuantitiesRequest();
        r.setName("Block C structure");
        r.setProjectId(project.getId());
        r.setItems(List.of(items));
        return r;
    }

    @Test
    void lineFromTheCatalogueTakesTheListingsNameUnitAndVatInclusivePrice() {
        BoQItemRequest picked = new BoQItemRequest();
        picked.setListingId(cement.getId());
        picked.setQuantity(new BigDecimal("400"));
        BoQItemRequest manual = new BoQItemRequest();
        manual.setItemName("Site clearance");
        manual.setUnit("m2");
        manual.setQuantity(new BigDecimal("1200"));
        manual.setUnitPrice(new BigDecimal("85"));

        BillOfQuantitiesResponse created = boqs.createBoQ(request(picked, manual));

        BoQItemResponse line = created.getItems().get(0);
        assertThat(line.getItemName()).isEqualTo("Derba OPC 42.5N");
        assertThat(line.getUnit()).isEqualTo("bag");
        assertThat(line.getUnitPrice()).isEqualByComparingTo("1150.00");
        assertThat(line.getTotalPrice()).isEqualByComparingTo("460000.00");
        assertThat(line.getCategoryId()).isEqualTo(cement.getCategory().getId());
        assertThat(line.getListingSlug()).isEqualTo(cement.getSlug());
        assertThat(line.getSellerName()).isEqualTo("Derba Distributors");
        assertThat(line.getCurrentUnitPrice()).isEqualByComparingTo("1150.00");
        assertThat(line.getListingAvailable()).isTrue();
        assertThat(created.getItems().get(1).getListingId()).isNull();
        assertThat(created.getTotalEstimatedCost()).isEqualByComparingTo("562000.00");

        // The listing's price moves; the line keeps its figure and reports today's price beside it.
        cement.setUnitPrice(new BigDecimal("1200.00"));
        listings.save(cement);
        BoQItemResponse later = boqs.getBoQById(created.getId()).getItems().get(0);
        assertThat(later.getUnitPrice()).isEqualByComparingTo("1150.00");
        assertThat(later.getCurrentUnitPrice()).isEqualByComparingTo("1380.00");

        // An archived listing no longer counts as available but the line survives.
        cement.setStatus(MarketListing.Status.ARCHIVED);
        listings.save(cement);
        assertThat(boqs.getBoQById(created.getId()).getItems().get(0).getListingAvailable())
                .isFalse();
    }

    @Test
    void overridesWinAndAnUnpricedListingStillNeedsAPrice() {
        BoQItemRequest picked = new BoQItemRequest();
        picked.setListingId(cement.getId());
        picked.setItemName("OPC for footings");
        picked.setQuantity(new BigDecimal("10"));
        picked.setUnitPrice(new BigDecimal("1100"));
        BoQItemResponse line = boqs.createBoQ(request(picked)).getItems().get(0);
        assertThat(line.getItemName()).isEqualTo("OPC for footings");
        assertThat(line.getUnitPrice()).isEqualByComparingTo("1100");

        cement.setPriceModel(MarketListing.PriceModel.ON_REQUEST);
        cement.setUnitPrice(null);
        listings.save(cement);
        BoQItemRequest unpriced = new BoQItemRequest();
        unpriced.setListingId(cement.getId());
        unpriced.setQuantity(BigDecimal.ONE);
        assertThatThrownBy(() -> boqs.createBoQ(request(unpriced)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("unit price is required");

        BoQItemRequest unknown = new BoQItemRequest();
        unknown.setListingId(UUID.randomUUID());
        unknown.setQuantity(BigDecimal.ONE);
        assertThatThrownBy(() -> boqs.createBoQ(request(unknown)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("not in the marketplace");
    }
}
