package com.housingplatform.ledger.dto;

import jakarta.validation.constraints.Size;

/** A note with an approval, or the reason for a rejection. */
public record JournalDecisionRequest(@Size(max = 1000, message = "Too long") String note) {}
