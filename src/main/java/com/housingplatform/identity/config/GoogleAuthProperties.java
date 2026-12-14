package com.housingplatform.identity.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** "Sign in with Google": the OAuth client id the frontend button is registered under. */
@Component
@ConfigurationProperties(prefix = "google.oauth")
@Getter
@Setter
public class GoogleAuthProperties {

    /** Web client id from Google Cloud Console (GOOGLE_OAUTH_CLIENT_ID). */
    private String clientId = "";

    /**
     * The client id used when {@link #clientId} is blank. The server's {@code .env} was copied from
     * a template that carries {@code GOOGLE_OAUTH_CLIENT_ID=}, and an empty environment value
     * replaces a {@code ${VAR:default}} default, so the production default lives in its own
     * property.
     */
    private String defaultClientId = "";

    private String jwkSetUri = "https://www.googleapis.com/oauth2/v3/certs";

    /** The client id tokens must be addressed to; empty when Google sign-in is off. */
    public String getClientId() {
        if (clientId != null && !clientId.isBlank()) {
            return clientId.trim();
        }
        return defaultClientId == null ? "" : defaultClientId.trim();
    }

    public boolean isConfigured() {
        return !getClientId().isEmpty();
    }
}
