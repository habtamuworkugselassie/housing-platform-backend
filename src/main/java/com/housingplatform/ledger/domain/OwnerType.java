package com.housingplatform.ledger.domain;

/** Whose account it is. */
public enum OwnerType {
    PLATFORM,
    /** A payment provider, for its clearing account. */
    PROVIDER,
    USER,
    ORGANIZATION
}
