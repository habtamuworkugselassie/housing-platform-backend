package com.housingplatform.ledger.service;

import com.housingplatform.ledger.dto.IntegrityReport;
import com.housingplatform.ledger.dto.RepairResult;

/**
 * Checks that the ledger misses nothing and adds up, and brings it up to date. Each module that
 * reports money says what the ledger should hold ({@link LedgerBookSource}); this compares.
 */
public interface LedgerIntegrityService {

    IntegrityReport check();

    /**
     * Records every fact that is missing (orders from before the ledger existed, or anything a
     * screen did not report). Each fact is recorded once, so it is safe to run again.
     */
    RepairResult repair();
}
