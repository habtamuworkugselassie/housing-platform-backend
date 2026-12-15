package com.housingplatform.reservation.service.impl;

import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.JournalKind;
import com.housingplatform.ledger.domain.LinkType;
import com.housingplatform.ledger.domain.MoneyChannel;
import com.housingplatform.ledger.domain.OperationKind;
import com.housingplatform.ledger.domain.OwnerType;
import com.housingplatform.ledger.dto.JournalRequestInput;
import com.housingplatform.ledger.dto.LedgerLinkRef;
import com.housingplatform.ledger.dto.LedgerOperationRef;
import com.housingplatform.ledger.dto.LedgerParty;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.ledger.service.LedgerBookSource;
import com.housingplatform.ledger.service.LedgerJournalService;
import com.housingplatform.reservation.domain.Booth;
import com.housingplatform.reservation.domain.ReservationPayment;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.repository.BoothRepository;
import com.housingplatform.reservation.repository.ReservationPaymentRepository;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.ReservationLedgerBook;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class ReservationLedgerBookImpl implements ReservationLedgerBook, LedgerBookSource {

    private static final String PAYMENT = "SPONSORSHIP_PAYMENT";
    private static final String RESERVATION = "SPONSORSHIP_RESERVATION";

    private final Ledger ledger;
    private final LedgerJournalService journal;
    private final ReservationPaymentRepository payments;
    private final SponsorshipReservationRepository reservations;
    private final BoothRepository booths;

    @Override
    public void sync(SponsorshipReservation r) {
        if (r == null || r.getId() == null) {
            return;
        }
        facts(r).forEach(ledger::record);
        proposeOffline(r);
    }

    @Override
    public String bookName() {
        return "Sponsorship reservations";
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPosting> expectedFacts() {
        List<LedgerPosting> out = new ArrayList<>();
        reservations.findAll().forEach(r -> out.addAll(facts(r)));
        return out;
    }

    @Override
    public void proposeEntries() {
        reservations.findAll().forEach(this::proposeOffline);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPosting> facts(SponsorshipReservation r) {
        List<LedgerPosting> out = new ArrayList<>();
        for (ReservationPayment p : payments.findByReservationIdOrderByCreatedAtDesc(r.getId())) {
            if (p.getStatus() != ReservationPayment.Status.PAID) {
                continue;
            }
            out.add(
                    base(r).type(LedgerTypes.SPONSORSHIP_RECEIVED)
                            .idempotencyKey(PAYMENT + ":" + p.getId() + ":RECEIVED")
                            .amount(p.getAmount())
                            .currency(Currency.fromCode(p.getCurrency()))
                            .sourceType(PAYMENT)
                            .sourceId(p.getId())
                            .channel(MoneyChannel.GATEWAY)
                            .provider(p.getPaymentProvider().name())
                            .externalReference(
                                    p.getProviderReference() != null
                                            ? p.getProviderReference()
                                            : p.getTxRef())
                            .occurredAt(p.getPaidAt())
                            .description(
                                    "Sponsorship payment for "
                                            + r.getPackageName()
                                            + ", "
                                            + r.getReference())
                            .build());
        }
        // A package given without payment has a value; no money moved.
        BigDecimal listPrice =
                r.getSponsorship() == null ? null : r.getSponsorship().getBasePrice();
        if (r.isComplimentary()
                && r.getStatus() != SponsorshipReservation.Status.CANCELLED
                && listPrice != null
                && listPrice.signum() > 0) {
            out.add(
                    base(r).type(LedgerTypes.SPONSORSHIP_COMPLIMENTARY)
                            .idempotencyKey(RESERVATION + ":" + r.getId() + ":COMPLIMENTARY")
                            .amount(listPrice)
                            .currency(Currency.fromCode(r.getCurrency()))
                            .sourceType(RESERVATION)
                            .sourceId(r.getId())
                            .description(
                                    "Complimentary "
                                            + r.getPackageName()
                                            + " for "
                                            + r.getCompany())
                            .build());
        }
        return out;
    }

    /**
     * What an admin marked as paid beyond the online payments was received outside the platform. It
     * is not posted on that one person's word: it goes to finance as an entry for a second person
     * to approve. Only the part not yet proposed is proposed.
     */
    private void proposeOffline(SponsorshipReservation r) {
        if (r.isComplimentary() || r.getAmountPaid() == null) {
            return;
        }
        BigDecimal online =
                payments.findByReservationIdOrderByCreatedAtDesc(r.getId()).stream()
                        .filter(p -> p.getStatus() == ReservationPayment.Status.PAID)
                        .map(ReservationPayment::getAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal offline = r.getAmountPaid().subtract(online);
        BigDecimal proposed =
                journal.proposedTotal(
                        JournalKind.OFFLINE_SPONSORSHIP_PAYMENT,
                        OperationKind.SPONSORSHIP,
                        r.getId());
        BigDecimal missing = offline.subtract(proposed);
        if (missing.signum() <= 0) {
            return;
        }
        journal.propose(
                JournalRequestInput.builder()
                        .kind(JournalKind.OFFLINE_SPONSORSHIP_PAYMENT)
                        .amount(missing)
                        .currency(Currency.fromCode(r.getCurrency()))
                        .partyType(OwnerType.ORGANIZATION)
                        .partyId(r.getOrganization() == null ? null : r.getOrganization().getId())
                        .partyName(r.getCompany())
                        .externalReference("Recorded on reservation " + r.getReference())
                        .note(
                                "Marked as paid on the reservation by an admin; confirm the money"
                                        + " arrived before approving.")
                        .operation(operation(r))
                        .requestKey(
                                RESERVATION
                                        + ":"
                                        + r.getId()
                                        + ":OFFLINE:"
                                        + offline.toPlainString())
                        .build());
    }

    private LedgerPosting.LedgerPostingBuilder base(SponsorshipReservation r) {
        List<LedgerLinkRef> links = new ArrayList<>();
        if (r.getSponsorship() != null) {
            links.add(
                    new LedgerLinkRef(
                            LinkType.SPONSORSHIP_PACKAGE,
                            r.getSponsorship().getId(),
                            r.getPackageName(),
                            r.getAmount()));
        }
        for (Booth b : booths.findByReservationId(r.getId())) {
            links.add(new LedgerLinkRef(LinkType.BOOTH, b.getId(), b.getCode(), b.getPriceEtb()));
        }
        return LedgerPosting.builder()
                .purpose(EntryPurpose.SPONSORSHIP)
                .operation(operation(r))
                .links(links)
                .orderReference(r.getReference())
                .payer(
                        LedgerParty.organization(
                                r.getOrganization() == null ? null : r.getOrganization().getId(),
                                r.getCompany()));
    }

    private static LedgerOperationRef operation(SponsorshipReservation r) {
        return new LedgerOperationRef(
                OperationKind.SPONSORSHIP,
                r.getId(),
                r.getReference(),
                r.getPackageName() + " · " + r.getCompany());
    }
}
