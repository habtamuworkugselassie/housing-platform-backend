package com.housingplatform.identity.service;

import com.housingplatform.identity.dto.AppleIdentity;

/**
 * Verifies the identity token the iPhone app got from Sign in with Apple: signature against Apple's
 * published keys, issuer, audience (our bundle id) and expiry. Only then is the identity trusted.
 */
public interface AppleIdTokenVerifier {

    boolean isConfigured();

    AppleIdentity verify(String identityToken);
}
