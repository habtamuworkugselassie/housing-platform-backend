package com.housingplatform.ledger.domain;

/** How a transaction relates to an earlier one. */
public enum TransactionRelationship {
    /** Undoes the earlier transaction line for line. */
    REVERSING
}
