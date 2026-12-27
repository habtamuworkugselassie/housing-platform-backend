package com.housingplatform.shared.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.shared.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PhoneNumberNormalizerTest {

    @ParameterizedTest
    @CsvSource({
        "0911223344, +251911223344",
        "911223344, +251911223344",
        "0711223344, +251711223344",
        "251911223344, +251911223344",
        "+251 911 22 33 44, +251911223344",
        "+251-911-223344, +251911223344",
        "00251911223344, +251911223344",
        "+14155552671, +14155552671"
    })
    void normalisesToE164(String raw, String expected) {
        assertThat(PhoneNumberNormalizer.toE164(raw)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "abc", "12345", "+0123456789", "0811223344"})
    void rejectsMalformedNumbers(String raw) {
        assertThatThrownBy(() -> PhoneNumberNormalizer.toE164(raw))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> PhoneNumberNormalizer.toE164(null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("required");
    }

    @ParameterizedTest
    @CsvSource({
        "911223344, +251911223344",
        "0911223344, +251911223344",
        "711223344, +251711223344",
        "251911223344, +251911223344",
        "+2510911223344, +251911223344",
        "2510911223344, +251911223344",
        "+251 911 22 33 44, +251911223344",
        "+14155552671, +14155552671"
    })
    void canonicalFormIsE164HoweverTheNumberWasTyped(String raw, String expected) {
        assertThat(PhoneNumberNormalizer.canonical(raw)).isEqualTo(expected);
    }

    @Test
    void canonicalNeverThrowsAndKeepsWhatItCannotRecognise() {
        assertThat(PhoneNumberNormalizer.canonical(null)).isNull();
        assertThat(PhoneNumberNormalizer.canonical("  ")).isNull();
        assertThat(PhoneNumberNormalizer.canonical(" ext 12 ")).isEqualTo("ext 12");
    }

    @ParameterizedTest
    @CsvSource({
        "+251, 0911223344",
        "+251, 911223344",
        "+251, 0111234567", // Addis landline
        "+251, 111234567",
        "+1, 4155552671",
        "+251, +251911223344" // number carrying its own country code
    })
    void validateContactPartsAcceptsFullNumbers(String countryCode, String number) {
        PhoneNumberNormalizer.validateContactParts(countryCode, number);
    }

    @ParameterizedTest
    @CsvSource(
            value = {"+251|", "+251|   ", "+251|null"},
            delimiter = '|',
            nullValues = "null")
    void validateContactPartsAllowsBlankAddAnotherRows(String countryCode, String number) {
        PhoneNumberNormalizer.validateContactParts(countryCode, number);
    }

    @ParameterizedTest
    @CsvSource({
        "+251, 9727", // the reported cut-off "+2519727"
        "+251, 97",
        "+251, abc"
    })
    void validateContactPartsRejectsCutOffNumbers(String countryCode, String number) {
        assertThatThrownBy(() -> PhoneNumberNormalizer.validateContactParts(countryCode, number))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("incomplete");
    }

    @Test
    void storedFormsCoverHowOlderAccountsSavedTheSameNumber() {
        assertThat(PhoneNumberNormalizer.storedForms("911223344"))
                .startsWith("+251911223344")
                .contains("0911223344", "+2510911223344", "251911223344", "911223344");
        assertThat(PhoneNumberNormalizer.storedForms("+14155552671"))
                .containsExactly("+14155552671");
        assertThat(PhoneNumberNormalizer.storedForms(null)).isEmpty();
    }
}
