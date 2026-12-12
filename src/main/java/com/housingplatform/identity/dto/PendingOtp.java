package com.housingplatform.identity.dto;

/**
 * An outstanding code and the channels it actually reached. Only a code that reached the phone (SMS
 * / WhatsApp) proves the phone number; an emailed code proves the email address.
 */
public record PendingOtp(
        String code, boolean reachedPhone, boolean reachedEmail, int failedAttempts) {}
