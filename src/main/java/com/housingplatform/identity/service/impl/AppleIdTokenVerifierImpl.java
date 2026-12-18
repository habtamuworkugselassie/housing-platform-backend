package com.housingplatform.identity.service.impl;

import com.housingplatform.identity.config.AppleAuthProperties;
import com.housingplatform.identity.dto.AppleIdentity;
import com.housingplatform.identity.service.AppleIdTokenVerifier;
import com.housingplatform.shared.exception.BusinessException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/** See {@link AppleIdTokenVerifier}. */
@Component
@RequiredArgsConstructor
public class AppleIdTokenVerifierImpl implements AppleIdTokenVerifier {

    private static final String ISSUER = "https://appleid.apple.com";

    private final AppleAuthProperties properties;
    private volatile JwtDecoder decoder;

    @Override
    public boolean isConfigured() {
        return properties.isConfigured();
    }

    @Override
    public AppleIdentity verify(String identityToken) {
        if (!properties.isConfigured()) {
            throw new BusinessException("Sign in with Apple is not configured on this server");
        }
        if (identityToken == null || identityToken.isBlank()) {
            throw new BusinessException("Apple credential is required");
        }
        Jwt jwt;
        try {
            jwt = decoder().decode(identityToken);
        } catch (JwtException e) {
            throw new BusinessException(
                    "Sign in with Apple could not be verified. Please try again.");
        }
        // Apple sends email_verified as the text "true" in some tokens and as a boolean in others.
        Object verified = jwt.getClaim("email_verified");
        return new AppleIdentity(
                jwt.getSubject(),
                jwt.getClaimAsString("email"),
                Boolean.TRUE.equals(verified) || "true".equalsIgnoreCase(String.valueOf(verified)));
    }

    private JwtDecoder decoder() {
        JwtDecoder local = decoder;
        if (local == null) {
            synchronized (this) {
                if (decoder == null) {
                    NimbusJwtDecoder nimbus =
                            NimbusJwtDecoder.withJwkSetUri(properties.getJwkSetUri()).build();
                    OAuth2TokenValidator<Jwt> issuer =
                            new JwtClaimValidator<String>(JwtClaimNames.ISS, ISSUER::equals);
                    OAuth2TokenValidator<Jwt> audience =
                            new JwtClaimValidator<List<String>>(
                                    JwtClaimNames.AUD,
                                    aud -> aud != null && aud.contains(properties.getClientId()));
                    nimbus.setJwtValidator(
                            new DelegatingOAuth2TokenValidator<>(
                                    new JwtTimestampValidator(), issuer, audience));
                    decoder = nimbus;
                }
                local = decoder;
            }
        }
        return local;
    }
}
