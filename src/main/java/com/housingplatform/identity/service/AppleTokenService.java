package com.housingplatform.identity.service;

/**
 * Apple's side of an account that signed in with Apple. App Review expects an app with Sign in with
 * Apple to tell Apple when such an account is deleted, so the person's link to the app is removed
 * from their Apple ID. That takes a token Apple hands out at sign-in.
 *
 * <p>Both calls do nothing (and never fail the caller) when the Apple key is not configured.
 */
public interface AppleTokenService {

    /**
     * Trades the one-time authorization code from a sign-in for a refresh token to keep; null when
     * that is not possible.
     */
    String refreshTokenFor(String authorizationCode);

    /** Tells Apple the person no longer uses the app. Best effort. */
    void revoke(String refreshToken);
}
