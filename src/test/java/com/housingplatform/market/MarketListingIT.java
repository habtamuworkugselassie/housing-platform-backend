package com.housingplatform.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.dto.MarketDtos.*;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ForbiddenOperationException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Seed, seller self-service, publish rules, public search with facets, compare. */
class MarketListingIT extends BaseIntegrationTest {

  @Autowired MarketCategoryService categories;
  @Autowired MarketListingService listings;
  @Autowired OrganizationRepository organizations;

  private Organization supplier;
  private Organization unverified;

  @BeforeEach
  void setUp() {
    categories.seedIfMissing();
    supplier =
        organizations.save(
            Organization.builder()
                .name("Derba Cement Distributors")
                .registrationNumber("REG-" + UUID.randomUUID())
                .type(Organization.OrganizationType.SUPPLIER)
                .status(Organization.OrganizationStatus.APPROVED)
                .businessRegistration("doc")
                .license("doc")
                .vatRegistration("doc")
                .tinRegistration("doc")
                .businessRegistrationNumber("1")
                .licenseNumber("2")
                .vatNumber("3")
                .tinNumber("4")
                .city("Addis Ababa")
                .build());
    unverified =
        organizations.save(
            Organization.builder()
                .name("New Supplies")
                .registrationNumber("REG-" + UUID.randomUUID())
                .type(Organization.OrganizationType.SUPPLIER)
                .status(Organization.OrganizationStatus.PENDING_APPROVAL)
                .build());
  }

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  private void actAs(Organization org) {
    Jwt jwt =
        Jwt.withTokenValue("t")
            .header("alg", "none")
            .subject(UUID.randomUUID().toString())
            .claim("organization_id", org.getId().toString())
            .claim("scope", "supplier")
            .build();
    SecurityContextHolder.getContext()
        .setAuthentication(new TestingAuthenticationToken(jwt, null, "ROLE_SUPPLIER"));
  }

  private UUID cementCategory() {
    return categories.loadBySlug("materials-cement").getId();
  }

  private ListingRequest cement(String title, String grade, BigDecimal price, boolean vatIncl) {
    ListingRequest r = new ListingRequest();
    r.setCategoryId(cementCategory());
    r.setTitle(title);
    r.setPriceModel(MarketListing.PriceModel.PER_UNIT);
    r.setUnitPrice(price);
    r.setUnit("bag");
    r.setVatInclusive(vatIncl);
    r.setStockQty(new BigDecimal("500"));
    r.setLeadTimeDays(3);
    r.setDeliveryAreas(List.of("Addis Ababa", "Oromia"));
    r.setAttributes(Map.of("grade", grade, "bagWeightKg", "50", "type", "OPC"));
    r.setPublish(true);
    return r;
  }

  @Test
  void seedCreatesGroupsAndCategoriesWithSchemas() {
    List<CategoryResponse> tree = categories.tree(false);
    assertThat(tree).extracting(CategoryResponse::getSlug).contains("materials", "construction-services", "professional-services");
    CategoryResponse cement =
        tree.stream().flatMap(g -> g.getChildren().stream()).filter(c -> c.getSlug().equals("materials-cement")).findFirst().orElseThrow();
    assertThat(cement.getAttributes()).extracting(AttributeDef::getKey).contains("grade", "bagWeightKg");
    assertThat(cement.getBaseUnit()).isEqualTo("bag");
    assertThat(cement.getAllowedOrgTypes()).contains(Organization.OrganizationType.SUPPLIER);
  }

  @Test
  void verifiedSellerPublishesDirectlyAndListingIsSearchableByFacet() {
    actAs(supplier);
    ListingResponse a = listings.create(cement("Derba OPC 42.5N", "42.5N", new BigDecimal("1150"), true));
    ListingResponse b = listings.create(cement("Dangote PPC 32.5R", "32.5R", new BigDecimal("1000"), false));
    assertThat(a.getStatus()).isEqualTo(MarketListing.Status.PUBLISHED);
    assertThat(a.getSlug()).startsWith("derba-opc-42-5n-");
    assertThat(a.getAttributes()).containsEntry("grade", "42.5N");

    SecurityContextHolder.clearContext();
    Page<ListingResponse> all =
        listings.search(new MarketListingService.SearchFilters(MarketCategory.Kind.PRODUCT, "materials", null, null, null, null, null, null, null, Map.of(), "priceAsc"), 0, 20);
    assertThat(all.getContent()).extracting(ListingResponse::getTitle).containsExactly("Dangote PPC 32.5R", "Derba OPC 42.5N");

    Page<ListingResponse> graded =
        listings.search(new MarketListingService.SearchFilters(null, "materials-cement", null, null, null, null, null, null, null, Map.of("grade", "42.5N"), null), 0, 20);
    assertThat(graded.getContent()).extracting(ListingResponse::getId).containsExactly(a.getId());

    Page<ListingResponse> ranged =
        listings.search(new MarketListingService.SearchFilters(null, null, null, null, null, null, null, null, null, Map.of("bagWeightKg", "40..60"), null), 0, 20);
    assertThat(ranged.getTotalElements()).isEqualTo(2);

    Page<ListingResponse> byText =
        listings.search(new MarketListingService.SearchFilters(null, null, "dangote", null, null, null, null, null, null, Map.of(), null), 0, 20);
    assertThat(byText.getContent()).extracting(ListingResponse::getId).containsExactly(b.getId());

    Page<ListingResponse> priced =
        listings.search(new MarketListingService.SearchFilters(null, null, null, new BigDecimal("1100"), null, null, null, "oromia", null, Map.of(), null), 0, 20);
    assertThat(priced.getContent()).extracting(ListingResponse::getId).containsExactly(a.getId());

    CompareResponse cmp = listings.compare(List.of(a.getId(), b.getId()));
    // 1000 exclusive of VAT becomes 1150 inclusive: tie on price, so the first (a) wins the min
    assertThat(cmp.getNormalisedPrice()).containsEntry(b.getId(), new BigDecimal("1150.00"));
    assertThat(cmp.getBest()).containsKey("price");
    assertThat(listings.priceHistory(a.getId())).hasSize(1);
  }

  @Test
  void unverifiedSellerGoesToReviewAndAdminApprovalPublishes() {
    actAs(unverified);
    ListingResponse r = listings.create(cement("Local cement", "32.5N", new BigDecimal("900"), true));
    assertThat(r.getStatus()).isEqualTo(MarketListing.Status.PENDING_REVIEW);
    assertThat(listings.existsPublic(r.getSlug())).isFalse();
    assertThat(listings.adminList(MarketListing.Status.PENDING_REVIEW, null, 0, 10).getTotalElements()).isEqualTo(1);
    listings.approve(r.getId(), null);
    assertThat(listings.existsPublic(r.getSlug())).isTrue();
  }

  @Test
  void rulesAreEnforced() {
    actAs(supplier);
    ListingRequest bad = cement("No price", "42.5N", null, true);
    assertThatThrownBy(() -> listings.create(bad)).isInstanceOf(BusinessException.class).hasMessageContaining("price");

    ListingRequest wrongEnum = cement("Odd grade", "99", new BigDecimal("10"), true);
    assertThatThrownBy(() -> listings.create(wrongEnum)).isInstanceOf(BusinessException.class).hasMessageContaining("Grade");

    ListingRequest service = cement("Design", "42.5N", new BigDecimal("10"), true);
    service.setCategoryId(categories.loadBySlug("services-architectural-design").getId());
    assertThatThrownBy(() -> listings.create(service)).isInstanceOf(ForbiddenOperationException.class);

    ListingResponse ok = listings.create(cement("Bulk me", "42.5N", new BigDecimal("1000"), true));
    BulkPriceRequest bulk = new BulkPriceRequest();
    bulk.setIds(List.of(ok.getId()));
    bulk.setPercent(new BigDecimal("10"));
    assertThat(listings.bulkPrice(bulk)).isEqualTo(1);
    assertThat(listings.mineOne(ok.getId()).getUnitPrice()).isEqualByComparingTo("1100.00");
    assertThat(listings.priceHistory(ok.getId())).hasSize(2);

    actAs(unverified);
    assertThatThrownBy(() -> listings.pause(ok.getId())).isInstanceOf(ForbiddenOperationException.class);
  }
}
