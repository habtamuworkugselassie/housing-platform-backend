package com.housingplatform.market.service.impl;

import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.LinkType;
import com.housingplatform.ledger.domain.OperationKind;
import com.housingplatform.ledger.dto.LedgerLinkRef;
import com.housingplatform.ledger.dto.LedgerOperationRef;
import com.housingplatform.ledger.dto.LedgerParty;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.ledger.service.LedgerBookSource;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.domain.TenderBid;
import com.housingplatform.market.repository.TenderBidRepository;
import com.housingplatform.market.repository.TenderRepository;
import com.housingplatform.market.service.TenderLedgerBook;
import com.housingplatform.shared.domain.Currency;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class TenderLedgerBookImpl implements TenderLedgerBook, LedgerBookSource {

    private static final String SOURCE = "TENDER_AWARD";

    private final Ledger ledger;
    private final TenderRepository tenders;
    private final TenderBidRepository bids;

    @Override
    public void sync(Tender t) {
        facts(t).forEach(ledger::record);
    }

    @Override
    public String bookName() {
        return "Tenders";
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPosting> expectedFacts() {
        List<LedgerPosting> out = new ArrayList<>();
        tenders.findAll().forEach(t -> out.addAll(facts(t)));
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPosting> facts(Tender t) {
        if (t.getId() == null
                || t.getStatus() != Tender.Status.AWARDED
                || t.getAwardedBidId() == null) {
            return List.of();
        }
        TenderBid bid = bids.findById(t.getAwardedBidId()).orElse(null);
        if (bid == null || bid.getTotalAmount() == null || bid.getTotalAmount().signum() <= 0) {
            return List.of();
        }
        List<LedgerLinkRef> links = new ArrayList<>();
        links.add(LedgerLinkRef.of(LinkType.TENDER, t.getId(), t.getTitle()));
        links.add(
                new LedgerLinkRef(
                        LinkType.TENDER_BID,
                        bid.getId(),
                        bid.getBidder() == null ? null : bid.getBidder().getName(),
                        bid.getTotalAmount()));
        if (t.getProjectId() != null) {
            links.add(LedgerLinkRef.of(LinkType.PROJECT, t.getProjectId(), null));
        }
        return List.of(
                LedgerPosting.builder()
                        .type(LedgerTypes.TENDER_AWARDED)
                        .purpose(EntryPurpose.TENDER)
                        .operation(
                                new LedgerOperationRef(
                                        OperationKind.TENDER,
                                        t.getId(),
                                        t.getReference(),
                                        t.getTitle()))
                        .links(links)
                        .idempotencyKey(SOURCE + ":" + t.getId() + ":" + bid.getId())
                        .amount(bid.getTotalAmount())
                        .currency(Currency.fromCode(bid.getCurrency()))
                        .sourceType(SOURCE)
                        .sourceId(bid.getId())
                        .orderReference(t.getReference())
                        // The company that posted the tender pays the company that won it.
                        .payer(
                                t.getDeveloper() == null
                                        ? null
                                        : LedgerParty.organization(
                                                t.getDeveloper().getId(),
                                                t.getDeveloper().getName()))
                        .payee(
                                bid.getBidder() == null
                                        ? null
                                        : LedgerParty.organization(
                                                bid.getBidder().getId(), bid.getBidder().getName()))
                        .occurredAt(t.getAwardedAt())
                        .description("Tender " + t.getReference() + " awarded")
                        .build());
    }
}
