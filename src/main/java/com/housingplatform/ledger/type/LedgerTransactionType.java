package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerPosting;
import java.util.List;

/**
 * One kind of transaction and the rule that turns a reported fact into debit and credit items. A
 * new kind of money movement is a new class here, registered as a bean; nothing else changes.
 */
public interface LedgerTransactionType {

    /** The name stored on the transaction; one of {@code LedgerTypes}. */
    String name();

    /** Two or three letters that start the reference number. */
    String shortCode();

    /** The type in words, for people reading the history. */
    String title();

    /** The group this type is listed under. */
    TypeFamily family();

    /** The items for this fact. They must balance; zero items are dropped before posting. */
    List<LedgerLine> lines(LedgerPosting posting);
}
