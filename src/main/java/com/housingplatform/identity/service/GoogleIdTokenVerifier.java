package com.housingplatform.identity.service;

import com.housingplatform.identity.dto.GoogleIdentity;

/**
 * Verifies a Google ID token the browser obtained from Google Identity Services: signature against
 * Google's published keys, issuer, audience (our client id) and expiry. Only then is the identity
 * inside trusted.
 */
public interface GoogleIdTokenVerifier {

    boolean isConfigured();

    GoogleIdentity verify(String idToken);
}
