package com.housingplatform.identity.config;

import java.util.ArrayList;
import java.util.List;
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

    /**
     * Client ids that are still accepted beside the current one: an id the website and the apps
     * used before, kept until the copies of the app that carry it have been updated.
     */
    private List<String> alsoAcceptedClientIds = new ArrayList<>();

    private String jwkSetUri = "https://www.googleapis.com/oauth2/v3/certs";

    /** The client id tokens must be addressed to; empty when Google sign-in is off. */
    public String getClientId() {
        if (clientId != null && !clientId.isBlank()) {
            return clientId.trim();
        }
        return defaultClientId == null ? "" : defaultClientId.trim();
    }

    /**
     * Every client id a sign-in may be addressed to: the current one, the built-in one, then the
     * older ones. The built-in id is accepted even when the environment names another, so a server
     * whose {@code .env} still carries a previous id keeps working when the website and the apps
     * move to a new one.
     */
    public List<String> acceptedClientIds() {
        List<String> ids = new ArrayList<>();
        if (getClientId().isEmpty()) {
            return ids;
        }
        ids.add(getClientId());
        List<String> others = new ArrayList<>();
        others.add(defaultClientId);
        if (alsoAcceptedClientIds != null) {
            others.addAll(alsoAcceptedClientIds);
        }
        others.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .filter(id -> !ids.contains(id))
                .forEach(ids::add);
        return ids;
    }

    public boolean isConfigured() {
        return !getClientId().isEmpty();
    }
}
