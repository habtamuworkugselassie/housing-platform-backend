package com.housingplatform.market;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.shared.seo.SeoHtmlRenderer;
import com.housingplatform.shared.seo.SeoPage;
import com.housingplatform.shared.seo.SeoService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What a search engine is served for a product page: its own title, canonical, price and text. */
class SeoPagesIT extends BaseIntegrationTest {
  @Autowired SeoService seo;
  @Autowired MarketListingRepository listings;
  @Autowired MarketCategoryService categories;
  @Autowired OrganizationRepository organizations;

  @Test
  void listingPageCarriesItsOwnMetadataAndMissingOnesAre404() {
    categories.seedIfMissing();
    Organization seller = organizations.save(Organization.builder().name("Derba Distributors").registrationNumber("R-" + UUID.randomUUID()).type(Organization.OrganizationType.SUPPLIER).status(Organization.OrganizationStatus.APPROVED).build());
    MarketCategory cat = categories.loadBySlug("materials-cement");
    MarketListing l = listings.save(MarketListing.builder().organization(seller).category(cat).kind(cat.getKind()).title("Derba OPC 42.5N").slug("derba-opc-seo").descriptionEn("Ordinary Portland cement for structural concrete.")
        .priceModel(MarketListing.PriceModel.PER_UNIT).unitPrice(new BigDecimal("1000")).vatInclusive(false).unit("bag").status(MarketListing.Status.PUBLISHED).build());

    SeoPage ok = seo.resolve("/seo-proxy/marketplace/listings/derba-opc-seo").orElseThrow();
    assertThat(ok.getStatus()).isEqualTo(200);
    String html = SeoHtmlRenderer.render(ok);
    assertThat(html).contains("<title>Derba OPC 42.5N | Ethio Build Connect</title>")
        .contains("<link rel=\"canonical\" href=\"https://ethiobuildconnect.et/marketplace/listings/derba-opc-seo\">")
        .contains("Seller: Derba Distributors").contains("Price: 1000 ETB per bag").contains("Ordinary Portland cement");

    assertThat(seo.resolve("/marketplace/listings/does-not-exist").orElseThrow().getStatus()).isEqualTo(410);
    assertThat(seo.resolve("/marketplace/tenders/TND-0000-NOPE").orElseThrow().getStatus()).isEqualTo(410);
    assertThat(seo.resolve("/properties/00000000-0000-0000-0000-000000000000").orElseThrow().getStatus()).isEqualTo(410);
    assertThat(seo.resolve("/some/unknown/page")).isEmpty();
  }

  @Test
  void fixedPagesHaveOwnMetadataAndOnlyTranslatedOnesHaveAmharic() {
    SeoPage en = seo.resolve("/directory/contractors").orElseThrow();
    assertThat(en.getTitle()).contains("Contractors Directory");
    assertThat(en.getCanonical()).isEqualTo("https://ethiobuildconnect.et/directory/contractors");
    assertThat(en.isIndexable()).isTrue();
    assertThat(en.getAlternates()).containsKeys("en", "am", "x-default");

    SeoPage am = seo.resolve("/am/directory/contractors/").orElseThrow();
    assertThat(am.getLocale()).isEqualTo("am");
    assertThat(am.getCanonical()).isEqualTo("https://ethiobuildconnect.et/am/directory/contractors");
    assertThat(am.isIndexable()).isTrue();

    // No Amharic text for the products board: the /am URL must not be offered for indexing.
    SeoPage amProducts = seo.resolve("/am/marketplace/products").orElseThrow();
    assertThat(amProducts.isIndexable()).isFalse();
    assertThat(amProducts.getAlternates()).isEmpty();
    assertThat(seo.resolve("/marketplace/products").orElseThrow().getAlternates()).isEmpty();
  }
}
