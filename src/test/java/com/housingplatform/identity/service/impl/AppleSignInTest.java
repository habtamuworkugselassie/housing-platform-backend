package com.housingplatform.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.identity.config.AppleAuthProperties;
import com.housingplatform.identity.dto.AppleIdentity;
import com.housingplatform.shared.exception.BusinessException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/**
 * Sign in with Apple against a stand-in for Apple's key server: a token is trusted only when Apple
 * signed it for this app, and the "client secret" sent back to Apple is signed with our key.
 */
class AppleSignInTest {

    private static final String BUNDLE = "com.ethiobuildconnect.housingplatformapp";
    private static HttpServer apple;
    private static RSAKey appleKey;
    private static String keysUri;

    @BeforeAll
    static void startApple() throws Exception {
        appleKey = new RSAKeyGenerator(2048).keyID("apple-key").generate();
        byte[] jwks =
                new JWKSet(appleKey.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        apple = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        apple.createContext(
                "/auth/keys",
                ex -> {
                    ex.getResponseHeaders().add("Content-Type", "application/json");
                    ex.sendResponseHeaders(200, jwks.length);
                    ex.getResponseBody().write(jwks);
                    ex.close();
                });
        apple.start();
        keysUri = "http://127.0.0.1:" + apple.getAddress().getPort() + "/auth/keys";
    }

    @AfterAll
    static void stopApple() {
        apple.stop(0);
    }

    private static AppleAuthProperties properties() {
        AppleAuthProperties p = new AppleAuthProperties();
        p.setDefaultClientId(BUNDLE);
        p.setJwkSetUri(keysUri);
        return p;
    }

    private static String token(String issuer, String audience, Instant expires, Object verified)
            throws Exception {
        SignedJWT jwt =
                new SignedJWT(
                        new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("apple-key").build(),
                        new JWTClaimsSet.Builder()
                                .issuer(issuer)
                                .audience(audience)
                                .subject("001234.abc")
                                .claim("email", "selam@privaterelay.appleid.com")
                                .claim("email_verified", verified)
                                .issueTime(Date.from(Instant.now().minusSeconds(30)))
                                .expirationTime(Date.from(expires))
                                .build());
        jwt.sign(new RSASSASigner(appleKey));
        return jwt.serialize();
    }

    @Test
    void trustsATokenAppleSignedForThisApp() throws Exception {
        AppleIdTokenVerifierImpl verifier = new AppleIdTokenVerifierImpl(properties());
        Instant later = Instant.now().plusSeconds(600);

        // Apple writes email_verified as text in some tokens and as a boolean in others.
        assertThat(verifier.verify(token("https://appleid.apple.com", BUNDLE, later, "true")))
                .isEqualTo(new AppleIdentity("001234.abc", "selam@privaterelay.appleid.com", true));
        assertThat(
                        verifier.verify(token("https://appleid.apple.com", BUNDLE, later, true))
                                .emailVerified())
                .isTrue();
    }

    @Test
    void refusesATokenForAnotherAppAnotherIssuerOrThePast() throws Exception {
        AppleIdTokenVerifierImpl verifier = new AppleIdTokenVerifierImpl(properties());
        Instant later = Instant.now().plusSeconds(600);
        for (String bad :
                new String[] {
                    token("https://appleid.apple.com", "com.someone.else", later, true),
                    token("https://evil.example", BUNDLE, later, true),
                    token(
                            "https://appleid.apple.com",
                            BUNDLE,
                            Instant.now().minusSeconds(600),
                            true),
                    "not-a-token"
                }) {
            assertThatThrownBy(() -> verifier.verify(bad))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("could not be verified");
        }
    }

    @Test
    void theSecretSentToAppleIsSignedWithOurKeyAndWithoutItNothingIsSent() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair pair = gen.generateKeyPair();
        String p8 =
                "-----BEGIN PRIVATE KEY-----\n"
                        + Base64.getMimeEncoder().encodeToString(pair.getPrivate().getEncoded())
                        + "\n-----END PRIVATE KEY-----";

        AppleAuthProperties p = properties();
        // No key configured: sign-in works, and nothing is asked of Apple.
        assertThat(p.canRevoke()).isFalse();
        AppleTokenServiceImpl off = new AppleTokenServiceImpl(p, RestClient.builder());
        assertThat(off.refreshTokenFor("code")).isNull();
        off.revoke("refresh");

        p.setTeamId("H2748NZ7D4");
        p.setKeyId("KEY1234567");
        p.setPrivateKey(p8);
        assertThat(p.canRevoke()).isTrue();
        SignedJWT secret =
                SignedJWT.parse(new AppleTokenServiceImpl(p, RestClient.builder()).clientSecret());
        assertThat(secret.verify(new ECDSAVerifier((ECPublicKey) pair.getPublic()))).isTrue();
        assertThat(secret.getHeader().getKeyID()).isEqualTo("KEY1234567");
        assertThat(secret.getJWTClaimsSet().getIssuer()).isEqualTo("H2748NZ7D4");
        assertThat(secret.getJWTClaimsSet().getSubject()).isEqualTo(BUNDLE);
        assertThat(secret.getJWTClaimsSet().getAudience())
                .containsExactly("https://appleid.apple.com");
    }
}
