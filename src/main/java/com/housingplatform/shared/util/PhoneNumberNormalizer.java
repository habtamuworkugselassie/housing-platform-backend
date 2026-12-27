package com.housingplatform.shared.util;

import com.housingplatform.shared.exception.BusinessException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Normalises a phone number to E.164 (purchase orders, quick registration). Ethiopian local forms
 * ({@code 09…}, {@code 07…}, {@code 2519…}) are expanded to {@code +251…}; any other well-formed
 * international number is accepted as given.
 */
public final class PhoneNumberNormalizer {

    private static final Pattern E164 = Pattern.compile("^\\+[1-9][0-9]{7,14}$");
    private static final Pattern ETHIOPIAN_LOCAL = Pattern.compile("^0?([79][0-9]{8})$");
    private static final Pattern ETHIOPIAN_INTL_NO_PLUS = Pattern.compile("^251([79][0-9]{8})$");

    /** A country code followed by the trunk zero, as forms that prefix +251 to "09…" produce. */
    private static final Pattern ETHIOPIAN_INTL_WITH_TRUNK_ZERO =
            Pattern.compile("^\\+?2510([79][0-9]{8})$");

    private PhoneNumberNormalizer() {}

    /**
     * The form a phone number is stored and looked up in: E.164 when the number can be recognised
     * (so 9…, 09…, 2519…, +25109… and +2519… all become +2519…), otherwise the input with its
     * punctuation trimmed. Never throws; blank gives null.
     */
    public static String canonical(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String digits = raw.trim().replaceAll("[\\s\\-().]", "");
        if (digits.startsWith("00")) {
            digits = "+" + digits.substring(2);
        }
        var trunk = ETHIOPIAN_INTL_WITH_TRUNK_ZERO.matcher(digits);
        if (trunk.matches()) {
            return "+251" + trunk.group(1);
        }
        try {
            return toE164(digits);
        } catch (BusinessException unrecognised) {
            return raw.trim();
        }
    }

    /**
     * Every way one number may have been stored before numbers were normalised on save, canonical
     * form first. Used to find accounts whose number was saved as typed (09…, +25109…).
     */
    public static List<String> storedForms(String raw) {
        String canonical = canonical(raw);
        if (canonical == null) {
            return List.of();
        }
        LinkedHashSet<String> forms = new LinkedHashSet<>();
        forms.add(canonical);
        if (canonical.matches("^\\+251[79][0-9]{8}$")) {
            String national = canonical.substring(4);
            forms.add("0" + national);
            forms.add("+2510" + national);
            forms.add("251" + national);
            forms.add(national);
        }
        forms.add(raw.trim());
        return new ArrayList<>(forms);
    }

    /**
     * Validates a contact phone kept as a separate country code and local number (as organization
     * contacts store them, concatenated for display as {@code countryCode + number}). Throws {@link
     * BusinessException} when the combined number is not a plausible phone number — e.g. the
     * cut-off {@code +2519727}, which is too short. A blank number is an empty "add another" row
     * and is allowed. Landlines and non-Ethiopian numbers pass through the generic E.164 check.
     */
    public static void validateContactParts(String countryCode, String number) {
        if (number == null || number.isBlank()) {
            return;
        }
        String n = number.trim();
        String combined =
                n.startsWith("+") ? n : ((countryCode == null ? "" : countryCode.trim()) + n);
        String canon = canonical(combined);
        if (canon == null || !E164.matcher(canon).matches()) {
            throw new BusinessException(
                    "Phone number '"
                            + combined
                            + "' looks incomplete. Enter a full number such as 09XXXXXXXX or +2519XXXXXXXX.");
        }
    }

    public static String toE164(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException("Contact phone number is required");
        }
        String digits = raw.trim().replaceAll("[\\s\\-().]", "");
        if (digits.startsWith("00")) {
            digits = "+" + digits.substring(2);
        }

        var local = ETHIOPIAN_LOCAL.matcher(digits);
        if (local.matches()) {
            return "+251" + local.group(1);
        }
        var intl = ETHIOPIAN_INTL_NO_PLUS.matcher(digits);
        if (intl.matches()) {
            return "+251" + intl.group(1);
        }
        if (E164.matcher(digits).matches()) {
            return digits;
        }
        throw new BusinessException(
                "Contact phone number '"
                        + raw
                        + "' is not a valid phone number. Use +2519XXXXXXXX or 09XXXXXXXX");
    }
}
