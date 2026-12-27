package com.housingplatform.market;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.construction.ConstructionTestAuth;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.dto.MarketDtos;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.shared.api.SitemapController;
import com.housingplatform.shared.seo.SeoCatalog;
import com.housingplatform.shared.seo.SeoHtmlRenderer;
import com.housingplatform.shared.seo.SeoPage;
import com.housingplatform.shared.seo.SeoService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What a search engine is served for a product page: its own title, canonical, price and text. */
class SeoPagesIT extends BaseIntegrationTest {
    @Autowired SeoService seo;
    @Autowired MarketListingRepository listings;
    @Autowired MarketCategoryService categories;
    @Autowired OrganizationRepository organizations;
    @Autowired SitemapController sitemap;
    @Autowired MarketListingService listingService;

    @Test
    void listingPageCarriesItsOwnMetadataAndMissingOnesAre404() {
        categories.seedIfMissing();
        Organization seller =
                organizations.save(
                        Organization.builder()
                                .name("Derba Distributors")
                                .registrationNumber("R-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.SUPPLIER)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        MarketCategory cat = categories.loadBySlug("materials-cement");
        MarketListing l =
                listings.save(
                        MarketListing.builder()
                                .organization(seller)
                                .category(cat)
                                .kind(cat.getKind())
                                .title("Derba OPC 42.5N")
                                .slug("derba-opc-seo")
                                .descriptionEn("Ordinary Portland cement for structural concrete.")
                                .priceModel(MarketListing.PriceModel.PER_UNIT)
                                .unitPrice(new BigDecimal("1000"))
                                .vatInclusive(false)
                                .unit("bag")
                                .status(MarketListing.Status.PUBLISHED)
                                .build());

        SeoPage ok = seo.resolve("/seo-proxy/marketplace/listings/derba-opc-seo").orElseThrow();
        assertThat(ok.getStatus()).isEqualTo(200);
        String html = SeoHtmlRenderer.render(ok);
        assertThat(html)
                .contains("<title>Derba OPC 42.5N | Ethio Build Connect</title>")
                .contains(
                        "<link rel=\"canonical\" href=\"https://ethiobuildconnect.et/marketplace/listings/derba-opc-seo\">")
                .contains("Seller: Derba Distributors")
                .contains("Price: 1000 ETB per bag")
                .contains("Ordinary Portland cement");

        assertThat(seo.resolve("/marketplace/listings/does-not-exist").orElseThrow().getStatus())
                .isEqualTo(410);
        assertThat(seo.resolve("/marketplace/tenders/TND-0000-NOPE").orElseThrow().getStatus())
                .isEqualTo(410);
        assertThat(
                        seo.resolve("/marketplace/properties/00000000-0000-0000-0000-000000000000")
                                .orElseThrow()
                                .getStatus())
                .isEqualTo(410);
        assertThat(seo.resolve("/some/unknown/page")).isEmpty();
    }

    @Test
    void fixedPagesHaveOwnMetadataAndOnlyTranslatedOnesHaveAmharic() {
        contractor();
        SeoPage en = seo.resolve("/directory/contractors").orElseThrow();
        assertThat(en.getTitle()).contains("Contractors Directory");
        assertThat(en.getCanonical())
                .isEqualTo("https://ethiobuildconnect.et/directory/contractors");
        assertThat(en.isIndexable()).isTrue();
        assertThat(en.getAlternates()).containsKeys("en", "am", "x-default");

        SeoPage am = seo.resolve("/am/directory/contractors/").orElseThrow();
        assertThat(am.getLocale()).isEqualTo("am");
        assertThat(am.getCanonical())
                .isEqualTo("https://ethiobuildconnect.et/am/directory/contractors");
        assertThat(am.isIndexable()).isTrue();

        // Every fixed page has its Amharic edition. A page without one would be a copy of the
        // English page under /am, which Google reports as "Excluded by 'noindex'".
        assertThat(SeoCatalog.all())
                .allSatisfy((k, e) -> assertThat(e.hasAmharic()).as(k).isTrue());
        organizations.saveAndFlush(
                Organization.builder()
                        .name("Merit Properties " + UUID.randomUUID())
                        .registrationNumber("R-" + UUID.randomUUID())
                        .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .build());
        SeoPage amDevelopers = seo.resolve("/am/directory/developers").orElseThrow();
        assertThat(amDevelopers.isIndexable()).isTrue();
        assertThat(amDevelopers.getTitle()).isEqualTo("የሪል እስቴት ገንቢዎች ማውጫ");
        assertThat(seo.resolve("/marketplace/products").orElseThrow().getAlternates())
                .containsKey("am");
    }

    @Test
    void theLivePageHasItsOwnMetadataButIsNotIndexedOrInTheSitemap() {
        SeoPage en = seo.resolve("/live").orElseThrow();
        assertThat(en.getTitle()).contains("Live");
        assertThat(en.getCanonical()).isEqualTo("https://ethiobuildconnect.et/live");
        // Social cards still read the OpenGraph tags, but search is not offered an often-empty
        // page.
        assertThat(en.isIndexable()).isFalse();
        assertThat(en.getImageUrl()).doesNotContain("share-card");
        assertThat(en.getAlternates()).containsKeys("en", "am", "x-default");

        SeoPage am = seo.resolve("/am/live").orElseThrow();
        assertThat(am.getLocale()).isEqualTo("am");
        assertThat(am.getCanonical()).isEqualTo("https://ethiobuildconnect.et/am/live");
        assertThat(am.isIndexable()).isFalse();

        // Not a catalogue entry, so the sitemap never lists it.
        assertThat(SeoCatalog.all()).doesNotContainKey("live");
    }

    @Test
    void listPagesLinkToRecordsAndRecordsCarryStructuredData() {
        categories.seedIfMissing();
        Organization seller =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Habesha Steel")
                                .city("Adama")
                                .description(
                                        "Rebar and steel profiles for builders. Delivery across Oromia.")
                                .registrationNumber("R-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.SUPPLIER)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        MarketCategory cat = categories.loadBySlug("materials-cement");
        listings.saveAndFlush(
                MarketListing.builder()
                        .organization(seller)
                        .category(cat)
                        .kind(cat.getKind())
                        .title("Rebar 12mm")
                        .slug("rebar-12-seo")
                        .descriptionEn("Deformed steel bar.")
                        .priceModel(MarketListing.PriceModel.PER_UNIT)
                        .unitPrice(new BigDecimal("500"))
                        .vatInclusive(true)
                        .unit("ton")
                        .brand("Ethio Steel")
                        .leadTimeDays(3)
                        .deliveryAreas("Addis Ababa,Oromia")
                        .status(MarketListing.Status.PUBLISHED)
                        .build());

        String products =
                SeoHtmlRenderer.render(seo.resolve("/marketplace/products").orElseThrow());
        assertThat(products)
                .contains("href=\"https://ethiobuildconnect.et/marketplace/listings/rebar-12-seo\"")
                .contains("\"@type\":\"ItemList\"")
                .contains("\"@type\":\"BreadcrumbList\"");
        String suppliers =
                SeoHtmlRenderer.render(seo.resolve("/directory/suppliers").orElseThrow());
        assertThat(suppliers)
                .contains("Habesha Steel")
                .contains("/directory/suppliers/habesha-steel\"")
                // A line about each company, in the links and in the ItemList.
                .contains("</a> - Supplier in Adama · Rebar and steel profiles for builders.</li>")
                .contains(
                        "\"description\":\"Supplier in Adama · Rebar and steel profiles for builders.\"")
                .doesNotContain("Delivery across Oromia");

        String detail =
                SeoHtmlRenderer.render(
                        seo.resolve("/marketplace/listings/rebar-12-seo").orElseThrow());
        assertThat(detail)
                .contains("\"@type\":\"Product\"")
                .contains("\"brand\":{\"@type\":\"Brand\",\"name\":\"Ethio Steel\"}")
                .contains("\"priceCurrency\":\"ETB\"")
                .doesNotContain("aggregateRating") // no reviews yet, so none is claimed
                .contains("MerchantReturnNotPermitted") // default: no returns
                .contains("\"@type\":\"OfferShippingDetails\"")
                .contains("\"maxValue\":3")
                .contains("Returns: not accepted")
                .contains("Lead time: 3 days");
        assertThat(detail)
                .doesNotContain("shippingRate")
                .doesNotContain("transitTime"); // the seller stated neither
    }

    @Test
    void productPageStatesDeliveryFeeAndTransitTimeOnceTheSellerSetsThem() {
        categories.seedIfMissing();
        Organization seller =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Abay Cement")
                                .registrationNumber("R-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.SUPPLIER)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        MarketCategory cat = categories.loadBySlug("materials-cement");
        listings.saveAndFlush(
                MarketListing.builder()
                        .organization(seller)
                        .category(cat)
                        .kind(cat.getKind())
                        .title("OPC cement")
                        .slug("opc-delivery-seo")
                        .priceModel(MarketListing.PriceModel.PER_UNIT)
                        .unitPrice(new BigDecimal("1500"))
                        .vatInclusive(true)
                        .unit("bag")
                        .leadTimeDays(1)
                        .deliveryFee(new BigDecimal("350.00"))
                        .deliveryDays(2)
                        .status(MarketListing.Status.PUBLISHED)
                        .build());
        listings.saveAndFlush(
                MarketListing.builder()
                        .organization(seller)
                        .category(cat)
                        .kind(cat.getKind())
                        .title("PPC cement")
                        .slug("ppc-free-delivery-seo")
                        .priceModel(MarketListing.PriceModel.PER_UNIT)
                        .unitPrice(new BigDecimal("1400"))
                        .vatInclusive(true)
                        .unit("bag")
                        .deliveryFee(BigDecimal.ZERO.setScale(2))
                        .status(MarketListing.Status.PUBLISHED)
                        .build());

        String paid =
                SeoHtmlRenderer.render(
                        seo.resolve("/marketplace/listings/opc-delivery-seo").orElseThrow());
        assertThat(paid)
                .contains(
                        "\"shippingRate\":{\"@type\":\"MonetaryAmount\",\"value\":\"350\",\"currency\":\"ETB\"}")
                .contains(
                        "\"transitTime\":{\"@type\":\"QuantitativeValue\",\"minValue\":0,\"maxValue\":2,\"unitCode\":\"DAY\"}")
                .contains(
                        "\"handlingTime\":{\"@type\":\"QuantitativeValue\",\"minValue\":0,\"maxValue\":1,\"unitCode\":\"DAY\"}")
                .contains("Delivery fee: 350 ETB")
                .contains("Delivery time: up to 2 days after dispatch");

        String free =
                SeoHtmlRenderer.render(
                        seo.resolve("/marketplace/listings/ppc-free-delivery-seo").orElseThrow());
        assertThat(free)
                .contains(
                        "\"shippingRate\":{\"@type\":\"MonetaryAmount\",\"value\":\"0\",\"currency\":\"ETB\"}")
                .contains("Delivery: free")
                .doesNotContain("transitTime");
    }

    /** Every page the sitemap lists must resolve to metadata whose canonical is that very URL. */
    @Test
    void everySitemapUrlHasItsOwnIndexablePage() {
        contractor();
        String xml = sitemap.getSitemap();
        java.util.regex.Matcher m =
                java.util.regex.Pattern.compile("<loc>([^<]+)</loc>").matcher(xml);
        java.util.Set<String> titles = new java.util.HashSet<>();
        int checked = 0;
        while (m.find()) {
            String url = m.group(1);
            String path = url.replace("https://ethiobuildconnect.et", "");
            if (path.isEmpty()
                    || path.equals("/")
                    || path.equals("/am")
                    || path.equals("/ethiopia-real-estate-market"))
                continue; // prerendered by the frontend build
            SeoPage page =
                    seo.resolve(path)
                            .orElseThrow(() -> new AssertionError("no SEO page for " + path));
            assertThat(page.getStatus()).as(path).isEqualTo(200);
            assertThat(page.getCanonical()).as(path).isEqualTo(url);
            assertThat(page.isIndexable()).as(path).isTrue();
            assertThat(titles.add(page.getTitle())).as("duplicate title for " + path).isTrue();
            checked++;
        }
        assertThat(checked).isGreaterThan(3);
        // Amharic is listed only for pages that have Amharic text.
        assertThat(xml)
                .contains("/am/directory/contractors")
                .doesNotContain("/organizations/")
                .doesNotContain("/real-estate<")
                .doesNotContain("<loc>https://ethiobuildconnect.et/properties/");
    }

    @Test
    void sellerCanSetAReturnWindowAndItShowsOnItsProductPages() {
        categories.seedIfMissing();
        Organization seller =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Derba Cement")
                                .registrationNumber("R-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.SUPPLIER)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        MarketCategory cat = categories.loadBySlug("materials-cement");
        listings.saveAndFlush(
                MarketListing.builder()
                        .organization(seller)
                        .category(cat)
                        .kind(cat.getKind())
                        .title("Derba OPC")
                        .slug("derba-returns-seo")
                        .descriptionEn("Cement.")
                        .priceModel(MarketListing.PriceModel.PER_UNIT)
                        .unitPrice(new BigDecimal("1000"))
                        .vatInclusive(true)
                        .unit("bag")
                        .status(MarketListing.Status.PUBLISHED)
                        .build());
        ConstructionTestAuth.signIn(UUID.randomUUID(), seller.getId(), "supplier");
        try {
            assertThat(listingService.returnPolicy().getType())
                    .isEqualTo(Organization.ReturnPolicy.NOT_PERMITTED);
            var set =
                    new MarketDtos.ReturnPolicyDto(
                            Organization.ReturnPolicy.FINITE_WINDOW,
                            7,
                            Organization.ReturnFees.FREE,
                            "Unopened bags only");
            listingService.updateReturnPolicy(set);
            org.assertj.core.api.Assertions.assertThatThrownBy(
                            () ->
                                    listingService.updateReturnPolicy(
                                            new MarketDtos.ReturnPolicyDto(
                                                    Organization.ReturnPolicy.FINITE_WINDOW,
                                                    null,
                                                    null,
                                                    null)))
                    .hasMessageContaining("how many days");
        } finally {
            ConstructionTestAuth.clear();
        }
        String html =
                SeoHtmlRenderer.render(
                        seo.resolve("/marketplace/listings/derba-returns-seo").orElseThrow());
        assertThat(html)
                .contains("MerchantReturnFiniteReturnWindow")
                .contains("\"merchantReturnDays\":7")
                .contains("FreeReturn")
                .contains("Returns: accepted within 7 days (free return)");
    }

    @Test
    void anEmptyListPageAsksNotToBeIndexedAndLeavesTheSitemapUntilItListsSomething() {
        SeoPage empty = seo.resolve("/directory/insurance").orElseThrow();
        assertThat(empty.getStatus()).isEqualTo(200);
        assertThat(empty.isIndexable()).isFalse();
        assertThat(sitemap.getSitemap()).doesNotContain("/directory/insurance<");

        organizations.saveAndFlush(
                Organization.builder()
                        .name("Nyala Insurance")
                        .registrationNumber("R-" + UUID.randomUUID())
                        .type(Organization.OrganizationType.INSURANCE)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .build());
        assertThat(seo.resolve("/directory/insurance").orElseThrow().isIndexable()).isTrue();
        assertThat(sitemap.getSitemap()).contains("/directory/insurance<");

        // A page that is not a list stays indexable whatever the data.
        assertThat(seo.resolve("/directory").orElseThrow().isIndexable()).isTrue();
    }

    @Test
    void companiesAreUnderTheDirectoryAndOldAddressesRedirect() {
        Organization dev =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Merit Properties PLC")
                                .registrationNumber("R-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        Organization twin =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Merit Properties, PLC")
                                .registrationNumber("R-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.DEVELOPER)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        assertThat(dev.getSlug()).isEqualTo("merit-properties-plc");
        assertThat(twin.getSlug()).isEqualTo("merit-properties-plc-2");

        String path = "/directory/developers/merit-properties-plc";
        SeoPage page = seo.resolve(path).orElseThrow();
        assertThat(page.getStatus()).isEqualTo(200);
        assertThat(page.getCanonical()).isEqualTo("https://ethiobuildconnect.et" + path);
        assertThat(SeoHtmlRenderer.render(page))
                .contains("\"name\":\"Real Estate Developers Directory in Ethiopia\"");

        // The old address, a wrong category and the old list pages move permanently.
        assertThat(seo.resolve("/organizations/" + dev.getId()).orElseThrow().getRedirect())
                .isEqualTo("https://ethiobuildconnect.et" + path);
        assertThat(seo.resolve("/am/organizations/" + dev.getId()).orElseThrow().getRedirect())
                .isEqualTo("https://ethiobuildconnect.et/am" + path);
        assertThat(seo.resolve("/directory/banks/merit-properties-plc").orElseThrow().getRedirect())
                .isEqualTo("https://ethiobuildconnect.et" + path);
        UUID id = UUID.randomUUID();
        assertThat(seo.resolve("/properties/" + id).orElseThrow().getRedirect())
                .isEqualTo("https://ethiobuildconnect.et/marketplace/properties/" + id);
        assertThat(seo.resolve("/buildings/" + id).orElseThrow().getRedirect())
                .isEqualTo("https://ethiobuildconnect.et/marketplace/buildings/" + id);
        for (String old :
                List.of("/real-estate", "/properties", "/buildings", "/marketplace/real-estate"))
            assertThat(seo.resolve(old).orElseThrow().getRedirect())
                    .as(old)
                    .isEqualTo("https://ethiobuildconnect.et/marketplace/properties");
        assertThat(seo.resolve("/am/real-estate").orElseThrow().getRedirect())
                .isEqualTo("https://ethiobuildconnect.et/am/marketplace/properties");
        assertThat(seo.resolve("/directory/developers/no-such-company").orElseThrow().getStatus())
                .isEqualTo(410);

        // The marketplace's front page links its four boards, properties first.
        SeoPage hub = seo.resolve("/marketplace").orElseThrow();
        assertThat(hub.isIndexable()).isTrue();
        assertThat(SeoHtmlRenderer.render(hub))
                .contains("href=\"https://ethiobuildconnect.et/marketplace/properties\"")
                .contains("href=\"https://ethiobuildconnect.et/marketplace/products\"")
                .contains("href=\"https://ethiobuildconnect.et/marketplace/services\"")
                .contains("href=\"https://ethiobuildconnect.et/marketplace/tenders\"");

        assertThat(sitemap.getSitemap())
                .contains("<loc>https://ethiobuildconnect.et" + path + "</loc>")
                .contains(
                        "<loc>https://ethiobuildconnect.et/directory/developers/merit-properties-plc-2</loc>");
    }

    @Test
    void sampleCompaniesAreServedButNotIndexedAndStayOutOfTheSitemap() {
        Organization real =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Genuine Realty PLC")
                                .registrationNumber("R-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .sample(false)
                                .build());
        Organization demo =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Demo Realty PLC")
                                .registrationNumber("R-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .sample(true)
                                .build());

        String realPath = "/directory/developers/" + real.getSlug();
        String demoPath = "/directory/developers/" + demo.getSlug();

        // The real company page is indexed; the demo one is still served (with its content) but
        // asks search engines not to index it.
        assertThat(seo.resolve(realPath).orElseThrow().isIndexable()).isTrue();
        SeoPage demoPage = seo.resolve(demoPath).orElseThrow();
        assertThat(demoPage.getStatus()).isEqualTo(200);
        assertThat(demoPage.isIndexable()).isFalse();
        assertThat(SeoHtmlRenderer.render(demoPage)).contains("noindex");

        // The sitemap lists the real company and leaves the demo one out.
        String xml = sitemap.getSitemap();
        assertThat(xml).contains("<loc>https://ethiobuildconnect.et" + realPath + "</loc>");
        assertThat(xml).doesNotContain("<loc>https://ethiobuildconnect.et" + demoPath + "</loc>");
    }

    /** One approved contractor, so the contractors directory has something to list. */
    private void contractor() {
        organizations.saveAndFlush(
                Organization.builder()
                        .name("Abay Contractors " + UUID.randomUUID())
                        .registrationNumber("R-" + UUID.randomUUID())
                        .type(Organization.OrganizationType.CONTRACTOR)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .build());
    }
}
