package com.housingplatform;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.loan.domain.LoanApplication.LoanApplicationStatus;
import com.housingplatform.loan.service.impl.LoanLedgerBookImpl;
import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder.PurchaseOrderStatus;
import com.housingplatform.purchase.domain.PurchaseBalancePayment;
import com.housingplatform.purchase.domain.PurchaseDeposit.DepositStatus;
import com.housingplatform.purchase.service.impl.PurchaseLedgerBookImpl;
import com.housingplatform.reservation.domain.ReservationPayment;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import org.junit.jupiter.api.Test;

/**
 * Nothing about money is left undecided. Every state a paid thing can be in is listed here with
 * what the ledger holds for it, or why it holds nothing. The switches have no default on purpose: a
 * new state does not compile until someone decides what it means for the books, here and in the
 * module's ledger book.
 */
class LedgerCoverageTest {

    private static final String NO_MONEY = "";

    private static String deposit(DepositStatus s) {
        return switch (s) {
            case DUE, PENDING, FAILED, CANCELLED -> NO_MONEY; // nothing was paid
            case WAIVED -> "DEPOSIT_WAIVED";
            case PAID -> "FUNDS_RECEIVED";
            case REFUND_PENDING, FORFEITED -> "FUNDS_RECEIVED, REFUND_OWED";
            case REFUNDED -> "FUNDS_RECEIVED, REFUND_OWED, REFUND_SENT";
        };
    }

    private static String balancePayment(PurchaseBalancePayment.Status s) {
        return switch (s) {
            case PENDING, SUBMITTED, FAILED, REJECTED, CANCELLED -> NO_MONEY; // not received
            case PAID -> "FUNDS_RECEIVED or FEE_RECEIVED";
            case REFUND_PENDING -> "received, then REFUND_OWED or FEE_REFUND_OWED";
            case REFUNDED -> "received, owed, then REFUND_SENT";
        };
    }

    private static String propertyOrder(PurchaseOrderStatus s) {
        return switch (s) {
                // An open order's money is in its deposit and payments, covered above.
            case PENDING_SELLER_REVIEW,
                    AWAITING_FINANCING,
                    FINANCING_APPROVED,
                    FINANCING_PARTIALLY_APPROVED,
                    FINANCING_REJECTED,
                    AWAITING_PAYMENT -> NO_MONEY;
            case COMPLETED -> "FINANCED_BY_BANK (if financed), SALE_SETTLED";
                // Closing turns what was paid into refunds owed, through the deposit and payments.
            case CANCELLED, REJECTED, EXPIRED -> NO_MONEY;
        };
    }

    private static String marketPayment(ProductOrder.PaymentStatus s) {
        return switch (s) {
            case NONE, PENDING, SUBMITTED, FAILED -> NO_MONEY; // not received
            case PAID -> "FUNDS_RECEIVED";
        };
    }

    private static String marketRefund(ProductOrder.RefundStatus s) {
        return switch (s) {
            case NONE -> NO_MONEY;
            case PENDING -> "REFUND_OWED or REFUND_OWED_BY_SELLER";
            case REFUNDED -> "owed, then REFUND_SENT";
        };
    }

    private static String marketOrder(ProductOrder.Status s) {
        return switch (s) {
            case PLACED, ACCEPTED, PAID, DISPATCHED, DELIVERED -> NO_MONEY; // via payment status
            case COMPLETED -> "SALE_SETTLED";
            case REJECTED, CANCELLED -> NO_MONEY; // via refund status
        };
    }

    private static String sponsorshipPayment(ReservationPayment.Status s) {
        return switch (s) {
            case PENDING, FAILED -> NO_MONEY;
            case PAID -> "SPONSORSHIP_RECEIVED";
        };
    }

    private static String reservation(SponsorshipReservation.Status s) {
        return switch (s) {
            case REQUESTED, AGREEMENT_SENT, SIGNED, CANCELLED -> NO_MONEY;
                // Online payments are recorded as they arrive; an amount an admin marked as paid
                // goes to finance as an entry for a second person. A complimentary package is a
                // memo entry whatever the status.
            case DEPOSIT_PAID, PAID -> "SPONSORSHIP_RECEIVED, or a finance entry for offline money";
        };
    }

    private static String tender(Tender.Status s) {
        return switch (s) {
            case DRAFT, OPEN, CLOSED, UNDER_EVALUATION, CANCELLED -> NO_MONEY; // no payments exist
            case AWARDED -> "TENDER_AWARDED (memo)";
        };
    }

    private static String loan(LoanApplicationStatus s) {
        return switch (s) {
            case DRAFT, SUBMITTED, UNDER_REVIEW, REJECTED -> NO_MONEY;
                // Disbursement and repayment happen at the bank, outside the platform.
            case APPROVED, DISBURSED, CLOSED -> "LOAN_APPROVED (memo)";
        };
    }

    @Test
    void everyMoneyStateIsDecided() {
        for (DepositStatus s : DepositStatus.values()) {
            assertThat(deposit(s)).isNotNull();
            // The book's own idea of "was paid" agrees with this list.
            assertThat(PurchaseLedgerBookImpl.DEPOSIT_RECEIVED.contains(s))
                    .isEqualTo(deposit(s).contains("FUNDS_RECEIVED"));
        }
        for (PurchaseBalancePayment.Status s : PurchaseBalancePayment.Status.values()) {
            assertThat(PurchaseLedgerBookImpl.PAYMENT_RECEIVED.contains(s))
                    .isEqualTo(!balancePayment(s).isEmpty());
        }
        for (PurchaseOrderStatus s : PurchaseOrderStatus.values()) {
            assertThat(propertyOrder(s)).isNotNull();
        }
        for (ProductOrder.PaymentStatus s : ProductOrder.PaymentStatus.values()) {
            assertThat(marketPayment(s)).isNotNull();
        }
        for (ProductOrder.RefundStatus s : ProductOrder.RefundStatus.values()) {
            assertThat(marketRefund(s)).isNotNull();
        }
        for (ProductOrder.Status s : ProductOrder.Status.values()) {
            assertThat(marketOrder(s)).isNotNull();
        }
        for (ReservationPayment.Status s : ReservationPayment.Status.values()) {
            assertThat(sponsorshipPayment(s)).isNotNull();
        }
        for (SponsorshipReservation.Status s : SponsorshipReservation.Status.values()) {
            assertThat(reservation(s)).isNotNull();
        }
        for (Tender.Status s : Tender.Status.values()) {
            assertThat(tender(s)).isNotNull();
        }
        for (LoanApplicationStatus s : LoanApplicationStatus.values()) {
            assertThat(LoanLedgerBookImpl.APPROVED.contains(s)).isEqualTo(!loan(s).isEmpty());
        }
    }
}
