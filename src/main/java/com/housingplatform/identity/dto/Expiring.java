package com.housingplatform.identity.dto;

import java.time.Instant;

public record Expiring<T>(T value, Instant expiresAt) {}
