package com.housingplatform.identity.service;

import com.housingplatform.identity.dto.AuthResponse;
import com.housingplatform.identity.dto.ChooseRoleRequest;
import com.housingplatform.identity.dto.ForgotPasswordRequest;
import com.housingplatform.identity.dto.GoogleLoginRequest;
import com.housingplatform.identity.dto.LoginRequest;
import com.housingplatform.identity.dto.QuickRegistrationRequest;
import com.housingplatform.identity.dto.RegistrationRequest;
import com.housingplatform.identity.dto.ResetPasswordRequest;

public interface AuthenticationService {

    AuthResponse login(LoginRequest request);

    AuthResponse refreshToken(String refreshToken);

    AuthResponse register(RegistrationRequest request);

    /**
     * Sets the workspace role a freshly signed-up user chose during onboarding (e.g. after Google
     * or Apple sign-in, which open a BUYER account). Only non-privileged roles are allowed, and
     * only while the account has not yet joined an organization or taken a company role; a company
     * role may link an existing approved organization of the matching type. Returns fresh tokens
     * because the role, and therefore the scopes, changed.
     */
    AuthResponse chooseWorkspaceRole(java.util.UUID userId, ChooseRoleRequest request);

    /**
     * Opens a BUYER account from a full name and a phone number (email and password optional),
     * signs the user in, and sends a WhatsApp verification code so the phone can be confirmed
     * later.
     */
    AuthResponse quickRegister(QuickRegistrationRequest request);

    /**
     * Signs in with a verified Google ID token. An unknown, verified Google email opens a BUYER
     * account on the spot; a known email signs into the existing account.
     */
    AuthResponse loginWithGoogle(GoogleLoginRequest request);

    /**
     * Signs in with a verified Apple identity token (the iPhone app). The account is the one that
     * signed in with this Apple ID before, else the one with the same verified email, else a new
     * BUYER account.
     */
    AuthResponse loginWithApple(com.housingplatform.identity.dto.AppleLoginRequest request);

    /**
     * Invalidates the given access token by adding it to the in-memory blacklist for the remainder
     * of its natural lifetime. Any subsequent request bearing this token will be rejected with 401.
     *
     * @param accessToken the raw JWT access token to invalidate (may be null if none was provided)
     */
    void logout(String accessToken);

    /**
     * Initiates password reset: creates a token, stores it, and sends an email with the reset link.
     * Does not reveal whether the email exists (always returns success for valid email format).
     */
    void requestPasswordReset(ForgotPasswordRequest request);

    /** Resets password using the token from the email link. Invalidates the token after use. */
    void resetPassword(ResetPasswordRequest request);

    /**
     * Records what a correct one-time code proved for the account registered with this phone: the
     * phone itself (code went by SMS/WhatsApp) and/or its email address (code went by email).
     */
    void markContactVerified(String phoneNumber, boolean phoneProven, boolean emailProven);

    void requestOtpLogin(String phoneNumber, String lang);

    AuthResponse confirmOtpLogin(String phoneNumber, String code);
}
