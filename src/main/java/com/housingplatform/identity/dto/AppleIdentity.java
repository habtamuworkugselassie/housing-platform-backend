package com.housingplatform.identity.dto;

/**
 * What Apple asserts about the person. {@code subject} is Apple's stable id for them in this app;
 * the email may be one of Apple's private relay addresses, and is missing when Apple leaves it out.
 */
public record AppleIdentity(String subject, String email, boolean emailVerified) {}
