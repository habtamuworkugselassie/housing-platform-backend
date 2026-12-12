package com.housingplatform.shared.security;

import io.jsonwebtoken.Claims;
import java.util.List;
import java.util.UUID;

public interface JwtTokenProvider {

    String generateToken(UUID userId, String email, List<String> scopes, List<String> roles);

    String generateToken(
            UUID userId,
            String email,
            List<String> scopes,
            List<String> roles,
            UUID organizationId);

    String generateRefreshToken(UUID userId);

    Claims parseClaims(String token);

    UUID getUserIdFromToken(String token);

    boolean validateToken(String token);
}
