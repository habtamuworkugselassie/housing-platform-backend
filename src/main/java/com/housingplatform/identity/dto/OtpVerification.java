package com.housingplatform.identity.dto;

/**
 * What a correct code proves. A code that reached the phone (SMS / WhatsApp) proves the phone
 * number; one that only reached the inbox proves the email address and nothing about the phone.
 */
public record OtpVerification(boolean valid, boolean phoneProven, boolean emailProven) {
    public static final OtpVerification INVALID = new OtpVerification(false, false, false);
}
