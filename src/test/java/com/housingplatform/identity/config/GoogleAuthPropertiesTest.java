package com.housingplatform.identity.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockPropertySource;

/** The production file must leave Google sign-in on whatever the server's .env says. */
class GoogleAuthPropertiesTest {

    private static final String PRODUCTION_ID =
            "43280441005-een68a92lo3mkej19jtdhgqaaeb4dvp6.apps.googleusercontent.com";

    /** The id of the Google Cloud project used until December 2026. */
    private static final String PREVIOUS_ID =
            "206754264893-5a744d6jfq3h6n6hhhs3ghtita301l0l.apps.googleusercontent.com";

    private GoogleAuthProperties prod(String envValue) throws Exception {
        StandardEnvironment env = new StandardEnvironment();
        if (envValue != null) {
            env.getPropertySources()
                    .addFirst(
                            new MockPropertySource("env")
                                    .withProperty("GOOGLE_OAUTH_CLIENT_ID", envValue));
        }
        List<PropertySource<?>> yaml =
                new YamlPropertySourceLoader()
                        .load("prod", new ClassPathResource("application-prod.yml"));
        yaml.forEach(env.getPropertySources()::addLast);
        ConfigurationPropertySources.attach(env);
        return Binder.get(env).bind("google.oauth", GoogleAuthProperties.class).get();
    }

    @Test
    void productionUsesTheBuiltInClientWhenTheVariableIsAbsent() throws Exception {
        assertThat(prod(null).getClientId()).isEqualTo(PRODUCTION_ID);
    }

    @Test
    void anEmptyVariableDoesNotSwitchGoogleSignInOff() throws Exception {
        GoogleAuthProperties p = prod("");
        assertThat(p.isConfigured()).isTrue();
        assertThat(p.getClientId()).isEqualTo(PRODUCTION_ID);
    }

    @Test
    void aSetVariableReplacesTheBuiltInClient() throws Exception {
        assertThat(prod("other.apps.googleusercontent.com").getClientId())
                .isEqualTo("other.apps.googleusercontent.com");
    }

    @Test
    void productionStillAcceptsThePreviousClient() throws Exception {
        assertThat(prod(null).acceptedClientIds()).containsExactly(PRODUCTION_ID, PREVIOUS_ID);
    }

    @Test
    void aServerStillNamingThePreviousClientAcceptsTheNewOneToo() throws Exception {
        assertThat(prod(PREVIOUS_ID).acceptedClientIds())
                .containsExactly(PREVIOUS_ID, PRODUCTION_ID);
    }

    @Test
    void nothingIsAcceptedWhenGoogleSignInIsOff() {
        GoogleAuthProperties off = new GoogleAuthProperties();
        off.setAlsoAcceptedClientIds(List.of(PREVIOUS_ID));
        assertThat(off.acceptedClientIds()).isEmpty();
    }

    @Test
    void offWhenNothingIsSet() {
        assertThat(new GoogleAuthProperties().isConfigured()).isFalse();
    }
}
