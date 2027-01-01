package com.housingplatform.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasswordResetTokenTest {

    @Test
    void whatIsStoredIsTheSha256OfTheTokenNotTheToken() {
        String stored = PasswordResetToken.fingerprint("abc");
        assertThat(stored)
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(stored).doesNotContain("abc").hasSize(64);
    }

    @Test
    void theSameTokenAlwaysGivesTheSameFingerprint() {
        assertThat(PasswordResetToken.fingerprint("x-y_z"))
                .isEqualTo(PasswordResetToken.fingerprint("x-y_z"))
                .isNotEqualTo(PasswordResetToken.fingerprint("x-y_Z"));
    }
}
