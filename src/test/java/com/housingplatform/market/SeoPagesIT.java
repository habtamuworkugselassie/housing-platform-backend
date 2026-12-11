package com.housingplatform.market;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.shared.api.SocialSeoController;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What a search engine is served for a product page: its own title, canonical, price and text. */
class SeoPagesIT extends BaseIntegrationTest {
  @Autowired SocialSeoController seo;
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

    var ok = seo.getListingSeo(l.getSlug());
    assertThat(ok.getStatusCode().value()).isEqualTo(200);
    assertThat(ok.getBody()).contains("<title>Derba OPC 42.5N | Ethio Build Connect</title>")
        .contains("<link rel=\"canonical\" href=\"https://ethiobuildconnect.et/marketplace/listings/derba-opc-seo\">")
        .contains("Seller: Derba Distributors").contains("Price: 1000 ETB per bag").contains("Ordinary Portland cement");

    assertThat(seo.getListingSeo("does-not-exist").getStatusCode().value()).isEqualTo(404);
    assertThat(seo.getTenderSeo("TND-0000-NOPE").getStatusCode().value()).isEqualTo(404);
  }
}
