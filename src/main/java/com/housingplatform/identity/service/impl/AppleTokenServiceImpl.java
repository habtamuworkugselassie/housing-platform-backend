package com.housingplatform.identity.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.housingplatform.identity.config.AppleAuthProperties;
import com.housingplatform.identity.service.AppleTokenService;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyFactory;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/** See {@link AppleTokenService}. */
@Service
@Slf4j
public class AppleTokenServiceImpl implements AppleTokenService {

    private final AppleAuthProperties properties;
    private final RestClient restClient;

    public AppleTokenServiceImpl(AppleAuthProperties properties, RestClient.Builder builder) {
        this.properties = properties;
        this.restClient = builder.build();
    }

    @Override
    public String refreshTokenFor(String authorizationCode) {
        if (!properties.canRevoke() || authorizationCode == null || authorizationCode.isBlank()) {
            return null;
        }
        try {
            MultiValueMap<String, String> form = credentials();
            form.add("grant_type", "authorization_code");
            form.add("code", authorizationCode);
            JsonNode body =
                    restClient
                            .post()
                            .uri(properties.getTokenUri())
                            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                            .body(form)
                            .retrieve()
                            .body(JsonNode.class);
            JsonNode token = body == null ? null : body.get("refresh_token");
            return token == null || token.isNull() ? null : token.asText();
        } catch (Exception e) {
            // Sign-in itself has succeeded; only the later revocation is lost.
            log.warn("Apple did not exchange the authorization code: {}", e.getMessage());
            return null;
        }
    }

    @Override
    public void revoke(String refreshToken) {
        if (!properties.canRevoke() || refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        try {
            MultiValueMap<String, String> form = credentials();
            form.add("token", refreshToken);
            form.add("token_type_hint", "refresh_token");
            restClient
                    .post()
                    .uri(properties.getRevokeUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            // The account is deleted here regardless; the person can also remove the app under
            // their Apple ID's "Sign in with Apple" settings.
            log.warn("Apple did not revoke a deleted account's token: {}", e.getMessage());
        }
    }

    private MultiValueMap<String, String> credentials() throws JOSEException {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", properties.getClientId());
        form.add("client_secret", clientSecret());
        return form;
    }

    /**
     * Apple's "client secret" is a short-lived token signed with the Sign in with Apple key: who we
     * are (team), which app (bundle id), valid for a few minutes.
     */
    String clientSecret() throws JOSEException {
        Instant now = Instant.now();
        SignedJWT jwt =
                new SignedJWT(
                        new JWSHeader.Builder(JWSAlgorithm.ES256)
                                .keyID(properties.getKeyId().trim())
                                .build(),
                        new JWTClaimsSet.Builder()
                                .issuer(properties.getTeamId().trim())
                                .subject(properties.getClientId())
                                .audience("https://appleid.apple.com")
                                .issueTime(Date.from(now))
                                .expirationTime(Date.from(now.plusSeconds(300)))
                                .build());
        jwt.sign(new ECDSASigner(privateKey()));
        return jwt.serialize();
    }

    /** The .p8 file's contents, with or without its BEGIN/END lines and line breaks. */
    private ECPrivateKey privateKey() {
        try {
            String base64 =
                    properties
                            .getPrivateKey()
                            .replace("\\n", "\n")
                            .replaceAll("-----[A-Z ]+-----", "")
                            .replaceAll("\\s", "");
            return (ECPrivateKey)
                    KeyFactory.getInstance("EC")
                            .generatePrivate(
                                    new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (Exception e) {
            throw new IllegalStateException("APPLE_SIGNIN_PRIVATE_KEY is not a valid .p8 key", e);
        }
    }
}
