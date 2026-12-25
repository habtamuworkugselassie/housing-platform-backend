package com.housingplatform.identity.dto;

/** A company asks for another TIN, and says why. */
public record TinChangeRequest(String tin, String reason) {}
