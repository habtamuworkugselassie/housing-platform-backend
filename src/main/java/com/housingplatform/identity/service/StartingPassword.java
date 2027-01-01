package com.housingplatform.identity.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The password every seeded company account starts with ({@code app.seed.default-password}, the one
 * {@code ConfirmedSponsorSeedServiceImpl} gives). It is shared and written down, so it only opens
 * the way to choosing another: an account that signs in with it must change it, and nobody may
 * choose it.
 */
@Component
public class StartingPassword {

    private final String value;

    public StartingPassword(
            @Value("${app.seed.default-password:Ethiobuildconnect@expo}") String value) {
        this.value = value == null ? "" : value;
    }

    /** True when {@code typed} is the starting password. */
    public boolean is(String typed) {
        return !value.isBlank() && value.equals(typed);
    }
}
