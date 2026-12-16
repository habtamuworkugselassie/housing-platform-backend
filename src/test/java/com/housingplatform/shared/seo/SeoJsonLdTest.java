package com.housingplatform.shared.seo;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.dto.MarketDtos.ListingResponse;
import com.housingplatform.property.dto.PropertyResponse;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Product markup Google can use: a product needs a price (offers) or reviews, or Search Console
 * reports "Either offers, review, or aggregateRating should be specified". Price on request is not
 * a price.
 */
class SeoJsonLdTest {

    private static ListingResponse listing(MarketCategory.Kind kind, BigDecimal price) {
        return ListingResponse.builder()
                .kind(kind)
                .title("RG-6 coaxial cable")
                .unitPrice(price)
                .currency("ETB")
                .build();
    }

    @Test
    void aProductWithoutAPriceOrReviewsIsNotMarkedAsAProduct() {
        assertThat(
                        SeoJsonLd.listing(
                                listing(MarketCategory.Kind.PRODUCT, null), "u", null, List.of()))
                .isNull();
        assertThat(
                        SeoJsonLd.listing(
                                listing(MarketCategory.Kind.PRODUCT, new BigDecimal("120")),
                                "u",
                                null,
                                List.of()))
                .contains("\"@type\":\"Product\"")
                .contains("\"offers\"");
        // A service is not a Product: it keeps its markup without a price.
        assertThat(
                        SeoJsonLd.listing(
                                listing(MarketCategory.Kind.SERVICE, null), "u", null, List.of()))
                .contains("\"@type\":\"Service\"");
    }

    @Test
    void aPropertyOnRequestPublishesNoPrice() {
        PropertyResponse onRequest = new PropertyResponse();
        onRequest.setTitle("Ground-floor shop");
        onRequest.setPriceETB(BigDecimal.ONE);
        assertThat(SeoJsonLd.property(onRequest, "u", null, null)).doesNotContain("offers");

        PropertyResponse priced = new PropertyResponse();
        priced.setTitle("Ground-floor shop, 12 m²");
        priced.setPriceETB(new BigDecimal("5400000"));
        assertThat(SeoJsonLd.property(priced, "u", null, null)).contains("\"price\":\"5400000\"");
    }
}
