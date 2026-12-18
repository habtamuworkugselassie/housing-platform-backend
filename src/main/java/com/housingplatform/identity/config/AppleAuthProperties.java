package com.housingplatform.identity.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * "Sign in with Apple" for the iPhone app.
 *
 * <p>Signing in needs only {@link #clientId}: the app's bundle id, which Apple puts in the identity
 * token as its audience. Telling Apple that an account was deleted (which App Review expects of an
 * app with Sign in with Apple) also needs the team id and a "Sign in with Apple" key from the Apple
 * Developer account; without them sign-in still works and the revocation is skipped.
 */
@Component
@ConfigurationProperties(prefix = "apple.signin")
@Getter
@Setter
public class AppleAuthProperties {

    /** The app's bundle id (APPLE_SIGNIN_CLIENT_ID). */
    private String clientId = "";

    /** Used when {@link #clientId} is blank, as with Google: an empty env value hides a default. */
    private String defaultClientId = "";

    /** Apple Developer team id (APPLE_SIGNIN_TEAM_ID). */
    private String teamId = "";

    /** Id of the "Sign in with Apple" key (APPLE_SIGNIN_KEY_ID). */
    private String keyId = "";

    /** The key itself: the contents of the .p8 file (APPLE_SIGNIN_PRIVATE_KEY). */
    private String privateKey = "";

    private String jwkSetUri = "https://appleid.apple.com/auth/keys";
    private String tokenUri = "https://appleid.apple.com/auth/token";
    private String revokeUri = "https://appleid.apple.com/auth/revoke";

    public String getClientId() {
        if (clientId != null && !clientId.isBlank()) {
            return clientId.trim();
        }
        return defaultClientId == null ? "" : defaultClientId.trim();
    }

    /** Sign-in can be verified. */
    public boolean isConfigured() {
        return !getClientId().isEmpty();
    }

    /** Apple can be asked for, and told to revoke, a person's tokens. */
    public boolean canRevoke() {
        return isConfigured() && notBlank(teamId) && notBlank(keyId) && notBlank(privateKey);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
