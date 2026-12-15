package com.housingplatform.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.ledger.domain.JournalKind;
import com.housingplatform.ledger.domain.LinkType;
import com.housingplatform.ledger.domain.OperationKind;
import com.housingplatform.ledger.dto.JournalRequestInput;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.ledger.service.LedgerJournalService;
import com.housingplatform.payment.domain.PaymentProvider;
import com.housingplatform.reservation.domain.Booth;
import com.housingplatform.reservation.domain.ReservationPayment;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.repository.BoothRepository;
import com.housingplatform.reservation.repository.ReservationPaymentRepository;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.impl.ReservationLedgerBookImpl;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** What a sponsorship reservation's money becomes in the ledger. */
class ReservationLedgerBookTest {

    private final Ledger ledger = mock(Ledger.class);
    private final LedgerJournalService journal = mock(LedgerJournalService.class);
    private final ReservationPaymentRepository payments = mock(ReservationPaymentRepository.class);
    private final BoothRepository booths = mock(BoothRepository.class);
    private final ReservationLedgerBookImpl book =
            new ReservationLedgerBookImpl(
                    ledger,
                    journal,
                    payments,
                    mock(SponsorshipReservationRepository.class),
                    booths);

    private SponsorshipReservation reservation;
    private Sponsorship gold;

    @BeforeEach
    void setUp() {
        gold =
                Sponsorship.builder()
                        .id(UUID.randomUUID())
                        .name("Gold")
                        .basePrice(new BigDecimal("500000"))
                        .build();
        reservation =
                SponsorshipReservation.builder()
                        .id(UUID.randomUUID())
                        .reference("SR-2026-0001")
                        .sponsorship(gold)
                        .packageName("Gold")
                        .company("Acme Cement")
                        .amount(new BigDecimal("500000"))
                        .currency("ETB")
                        .status(SponsorshipReservation.Status.DEPOSIT_PAID)
                        .build();
        when(payments.findByReservationIdOrderByCreatedAtDesc(any())).thenReturn(List.of());
        when(booths.findByReservationId(any())).thenReturn(List.of());
        when(journal.proposedTotal(any(), any(), any())).thenReturn(BigDecimal.ZERO);
    }

    private ReservationPayment online(String amount) {
        return ReservationPayment.builder()
                .id(UUID.randomUUID())
                .reservation(reservation)
                .amount(new BigDecimal(amount))
                .currency("ETB")
                .status(ReservationPayment.Status.PAID)
                .paymentProvider(PaymentProvider.CHAPA)
                .txRef("TX-1")
                .build();
    }

    @Test
    void anOnlinePaymentIsRecordedAndLinkedToThePackageAndTheBooths() {
        when(payments.findByReservationIdOrderByCreatedAtDesc(reservation.getId()))
                .thenReturn(List.of(online("125000")));
        when(booths.findByReservationId(reservation.getId()))
                .thenReturn(
                        List.of(
                                Booth.builder()
                                        .id(UUID.randomUUID())
                                        .code("A101")
                                        .priceEtb(new BigDecimal("90000"))
                                        .build()));
        reservation.setAmountPaid(new BigDecimal("125000"));
        book.sync(reservation);

        ArgumentCaptor<LedgerPosting> posted = ArgumentCaptor.forClass(LedgerPosting.class);
        verify(ledger).record(posted.capture());
        LedgerPosting p = posted.getValue();
        assertThat(p.type()).isEqualTo(LedgerTypes.SPONSORSHIP_RECEIVED);
        assertThat(p.amount()).isEqualByComparingTo("125000");
        assertThat(p.operation().kind()).isEqualTo(OperationKind.SPONSORSHIP);
        assertThat(p.operation().subjectId()).isEqualTo(reservation.getId());
        assertThat(p.links())
                .extracting(l -> l.type() + ":" + l.label())
                .containsExactly(LinkType.SPONSORSHIP_PACKAGE + ":Gold", LinkType.BOOTH + ":A101");
        // Everything paid came in online: there is nothing for finance to confirm.
        verify(journal, never()).propose(any());
    }

    @Test
    void moneyAnAdminMarkedAsPaidGoesToFinanceAndIsNotPostedDirectly() {
        when(payments.findByReservationIdOrderByCreatedAtDesc(reservation.getId()))
                .thenReturn(List.of(online("125000")));
        reservation.setAmountPaid(new BigDecimal("500000"));
        book.sync(reservation);

        ArgumentCaptor<JournalRequestInput> proposed =
                ArgumentCaptor.forClass(JournalRequestInput.class);
        verify(journal).propose(proposed.capture());
        JournalRequestInput in = proposed.getValue();
        assertThat(in.kind()).isEqualTo(JournalKind.OFFLINE_SPONSORSHIP_PAYMENT);
        // The part that did not come in online.
        assertThat(in.amount()).isEqualByComparingTo("375000");
        assertThat(in.partyName()).isEqualTo("Acme Cement");
        assertThat(in.operation().subjectId()).isEqualTo(reservation.getId());
        assertThat(in.requestKey()).contains(reservation.getId().toString());
        // Only the online payment reached the ledger.
        ArgumentCaptor<LedgerPosting> posted = ArgumentCaptor.forClass(LedgerPosting.class);
        verify(ledger).record(posted.capture());
        assertThat(posted.getValue().amount()).isEqualByComparingTo("125000");
    }

    @Test
    void onlyThePartNotYetProposedIsProposed() {
        reservation.setAmountPaid(new BigDecimal("300000"));
        when(journal.proposedTotal(
                        JournalKind.OFFLINE_SPONSORSHIP_PAYMENT,
                        OperationKind.SPONSORSHIP,
                        reservation.getId()))
                .thenReturn(new BigDecimal("200000"));
        book.sync(reservation);

        ArgumentCaptor<JournalRequestInput> proposed =
                ArgumentCaptor.forClass(JournalRequestInput.class);
        verify(journal).propose(proposed.capture());
        assertThat(proposed.getValue().amount()).isEqualByComparingTo("100000");
    }

    @Test
    void aComplimentaryPackageIsAMemoAtItsListPriceAndRaisesNoPayment() {
        reservation.setComplimentary(true);
        reservation.setAmount(BigDecimal.ZERO);
        reservation.setAmountPaid(BigDecimal.ZERO);
        book.sync(reservation);

        ArgumentCaptor<LedgerPosting> posted = ArgumentCaptor.forClass(LedgerPosting.class);
        verify(ledger).record(posted.capture());
        assertThat(posted.getValue().type()).isEqualTo(LedgerTypes.SPONSORSHIP_COMPLIMENTARY);
        assertThat(posted.getValue().amount()).isEqualByComparingTo("500000");
        verify(journal, never()).propose(any());
    }
}
