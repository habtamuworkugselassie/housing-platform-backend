package com.housingplatform.shared.seo.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PublicIndexImplTest {

    @Test
    void aCompanyLineSaysWhatItIsWhereAndWhetherItIsVerified() {
        Map<String, Object> r = new HashMap<>();
        r.put("type", "REAL_ESTATE_COMPANY");
        r.put("city", "Addis Ababa");
        r.put("description", "  Apartments   in Bole and CMC.\nShops in Piassa.");
        assertThat(PublicIndexImpl.companySummary(r))
                .isEqualTo("Real estate company in Addis Ababa · Apartments in Bole and CMC.");

        for (String c :
                new String[] {
                    "business_registration",
                    "license",
                    "vat_registration",
                    "tin_registration",
                    "business_registration_number",
                    "license_number",
                    "vat_number",
                    "tin_number"
                }) r.put(c, "x");
        assertThat(PublicIndexImpl.companySummary(r))
                .isEqualTo(
                        "Real estate company in Addis Ababa · Verified · Apartments in Bole and CMC.");
    }

    @Test
    void aCompanyWithNothingFilledInIsStillDescribedByItsType() {
        Map<String, Object> r = new HashMap<>();
        r.put("type", "CONTRACTOR");
        r.put("city", " ");
        assertThat(PublicIndexImpl.companySummary(r)).isEqualTo("Contractor");
    }

    @Test
    void aLongDescriptionIsCutAtAWord() {
        String s = PublicIndexImpl.firstSentence("word ".repeat(60));
        assertThat(s).endsWith("word…").hasSizeLessThanOrEqualTo(160);
        assertThat(PublicIndexImpl.firstSentence("ቤቶች እንሰራለን። ሌላ")).isEqualTo("ቤቶች እንሰራለን።");
    }
}
