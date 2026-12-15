/**
 * The double-entry ledger: every movement of money the platform knows about, as a transaction with
 * balanced debit and credit items.
 *
 * <p>This is an independent module. It owns its tables, its migration and its endpoints, and it
 * imports nothing from the other feature modules. They reach it only through {@link
 * com.housingplatform.ledger.service.Ledger} and the records in {@code ledger.dto}; {@code
 * LedgerBoundaryTest} holds both sides to that.
 */
package com.housingplatform.ledger;
