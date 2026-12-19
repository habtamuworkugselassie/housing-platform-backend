package com.housingplatform.translation.api;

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
    }

    @Test
    void anAccountsOwnDataAndTheAdminPortalNeverAre() {
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/auth/me")).isFalse();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/users/5")).isFalse();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/organizations/9/users"))
                .isFalse();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/organizations/my")).isFalse();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/organizations/my-organization"))
                .isFalse();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/seller/listings")).isFalse();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/admin/market/categories"))
                .isFalse();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/purchase-orders/7")).isFalse();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/properties/3/documents"))
                .isFalse();
        assertThat(ContentLocalizationAdvice.localizable("/api/v1/public/translations/am"))
                .isFalse();
        assertThat(ContentLocalizationAdvice.localizable(null)).isFalse();
    }
}
