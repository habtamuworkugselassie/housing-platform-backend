package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.TypeFamily;

/** A transaction type, for a filter. */
public record LedgerTypeResponse(
        String name, String shortCode, String title, TypeFamily family, String familyTitle) {}
