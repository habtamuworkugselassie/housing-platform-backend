package com.housingplatform.market.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.LinkType;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.domain.TenderBid;
import com.housingplatform.market.repository.TenderBidRepository;
import com.housingplatform.market.repository.TenderRepository;
import com.housingplatform.market.service.impl.TenderLedgerBookImpl;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A tender moves no money through the platform; its award is kept as a memo, linked to it. */
class TenderLedgerBookTest {

    private final TenderBidRepository bids = mock(TenderBidRepository.class);
    private final TenderLedgerBookImpl book =
            new TenderLedgerBookImpl(mock(Ledger.class), mock(TenderRepository.class), bids);

    private static Organization org(String name) {
        return Organization.builder().id(UUID.randomUUID()).name(name).build();
    }

    @Test
    void anAwardIsAMemoEntryLinkedToTheTenderTheWinningBidAndTheProject() {
        Organization developer = org("Dream Teams");
        Organization bidder = org("Gemishu Construction");
        TenderBid bid =
                TenderBid.builder()
                        .id(UUID.randomUUID())
                        .bidder(bidder)
                        .totalAmount(new BigDecimal("48000000"))
                        .currency("ETB")
                        .build();
        Tender tender =
                Tender.builder()
                        .id(UUID.randomUUID())
                        .reference("TND-2026-0007")
                        .title("Block C superstructure")
                        .developer(developer)
                        .projectId(UUID.randomUUID())
                        .status(Tender.Status.AWARDED)
                        .awardedBidId(bid.getId())
                        .build();
        when(bids.findById(bid.getId())).thenReturn(Optional.of(bid));

        assertThat(book.facts(tender))
                .singleElement()
                .satisfies(
                        (LedgerPosting p) -> {
                            assertThat(p.type()).isEqualTo(LedgerTypes.TENDER_AWARDED);
                            assertThat(p.purpose()).isEqualTo(EntryPurpose.TENDER);
                            assertThat(p.amount()).isEqualByComparingTo("48000000");
                            assertThat(p.orderReference()).isEqualTo("TND-2026-0007");
                            assertThat(p.payer().name()).isEqualTo("Dream Teams");
                            assertThat(p.payee().name()).isEqualTo("Gemishu Construction");
                            assertThat(p.links())
                                    .extracting(l -> l.type())
                                    .containsExactly(
                                            LinkType.TENDER, LinkType.TENDER_BID, LinkType.PROJECT);
                        });
    }

    @Test
    void aTenderThatIsNotAwardedHasNothingInTheLedger() {
        Tender open = Tender.builder().id(UUID.randomUUID()).status(Tender.Status.OPEN).build();
        assertThat(book.facts(open)).isEmpty();
    }
}
