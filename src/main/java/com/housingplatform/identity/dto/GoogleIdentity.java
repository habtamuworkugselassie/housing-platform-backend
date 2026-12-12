package com.housingplatform.identity.dto;

/** What Google asserts about the person. */
public record GoogleIdentity(
        String subject,
        String email,
        boolean emailVerified,
        String givenName,
        String familyName,
        String fullName,
        String pictureUrl) {}
