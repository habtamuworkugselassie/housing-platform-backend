package com.housingplatform.identity.dto;

import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse {
    private String accessToken;
    private String tokenType;
    private Long expiresIn; // seconds
    private String refreshToken;
    private UUID userId;
    private String email;
    private String firstName;
    private String lastName;
    private List<String> scopes;
    private List<String> roles;

    /**
     * True only when this sign-in just created the account (a brand-new Google/Apple user). The
     * website and app use it to show the "choose your workspace role" onboarding step once, without
     * prompting returning buyers.
     */
    private boolean newUser;

    /**
     * True when the account signed in with the password every seeded sponsor account starts with.
     * The website and the app then send the user to choose their own before anything else.
     */
    private boolean passwordChangeRequired;
}
