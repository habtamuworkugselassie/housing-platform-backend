package com.housingplatform.identity.service;

import com.housingplatform.identity.dto.OtpVerification;

public interface VerificationService {

    /**
     * Generates a secure 6-digit OTP for the phone number and delivers it over every configured
     * channel: SMS (Brevo), WhatsApp (Twilio) and email to the account registered with that number.
     *
     * @param lang "am" for Amharic copy, anything else for English
     */
    void sendOtp(String phoneNumber, String lang);

    /** Checks and consumes the code. */
    OtpVerification verify(String phoneNumber, String code);
}
