package com.housingplatform.ledger.dto;

/**
 * What a repair did.
 *
 * @param recorded facts that were missing and are now in the ledger
 * @param stillOpen gaps a repair cannot close by itself: an amount that differs from the record
 */
public record RepairResult(int recorded, int stillOpen) {}
