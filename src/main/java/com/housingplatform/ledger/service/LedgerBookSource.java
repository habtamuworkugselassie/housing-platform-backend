package com.housingplatform.ledger.service;

import com.housingplatform.ledger.dto.LedgerPosting;
import java.util.List;

/**
 * A module that reports money to the ledger. It can say, from its own records, every fact the
 * ledger should hold. That is what lets the ledger check that nothing is missing and repair it,
 * without knowing anything about the module.
 */
public interface LedgerBookSource {

    /** A short name for reports: "Property sales", "Marketplace orders". */
    String bookName();

    /** Every fact about money that is true in this module's records now. */
    List<LedgerPosting> expectedFacts();

    /**
     * Raises any finance entry this module's records call for and has not raised yet (an amount an
     * admin marked as paid by hand). Most modules have none.
     */
    default void proposeEntries() {}
}
