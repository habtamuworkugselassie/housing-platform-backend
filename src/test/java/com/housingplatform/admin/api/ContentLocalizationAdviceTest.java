package com.housingplatform.admin.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ContentLocalizationAdviceTest {

    @Test
    void whatThePublicPagesReadIsLocalized() {
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/properties")).isTrue();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/properties/123")).isTrue();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/market/listings/cable")).isTrue();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/market/tenders")).isTrue();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/organizations/9/reviews"))
                .isTrue();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/sponsorships/active")).isTrue();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/exhibition/live")).isTrue();
        // An address nobody listed is localized too: nothing public is named in code.
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/showrooms/4")).isTrue();
    }

    @Test
    void anAccountsOwnDataPrivateWritingAndTheAdminPortalNeverAre() {
        for (String path :
                new String[] {
                    "/api/v1/auth/me",
                    "/api/v1/users/5",
                    "/api/v1/organizations/9/users",
                    "/api/v1/organizations/mine",
                    "/api/v1/organizations/my-company",
                    "/api/v1/properties/my-organization",
                    "/api/v1/seller/listings",
                    "/api/v1/admin/market/categories",
                    "/api/v1/purchase-orders/7",
                    "/api/v1/market/orders/3",
                    "/api/v1/enquiries",
                    "/api/v1/property-conversations/2",
                    "/api/v1/properties/3/documents",
                    "/api/v1/notifications",
                    "/api/v1/public/translations/am",
                    "/elsewhere"
                }) {
            assertThat(ContentLocalizationAdvice.localizable(path)).as(path).isFalse();
        }
        assertThat(ContentLocalizationAdvice.localizable(null)).isFalse();
    }

    @Test
    void aSavedRecordIsTranslatedAtOnceButPrivateWritingIsNeverSentToTheMachine() {
        assertThat(ContentLocalizationAdvice.authored("/api/v1/seller/listings")).isTrue();
        assertThat(ContentLocalizationAdvice.authored("/api/v1/properties/3")).isTrue();
        assertThat(ContentLocalizationAdvice.authored("/api/v1/developer/tenders")).isTrue();
        assertThat(ContentLocalizationAdvice.authored("/api/v1/organizations/9")).isTrue();
        for (String path :
                new String[] {
                    "/api/v1/enquiries",
                    "/api/v1/market/orders",
                    "/api/v1/market/quotes",
                    "/api/v1/bids",
                    "/api/v1/auth/login",
                    "/api/v1/organizations/9/users",
                    "/api/v1/properties/3/documents",
                    "/api/v1/property-conversations/2/messages",
                    "/api/v1/purchase-orders"
                }) {
            assertThat(ContentLocalizationAdvice.authored(path)).as(path).isFalse();
        }
    }
}
