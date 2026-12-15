package com.housingplatform.market.service.impl;

import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.LinkType;
import com.housingplatform.ledger.domain.MoneyChannel;
import com.housingplatform.ledger.domain.OperationKind;
import com.housingplatform.ledger.dto.LedgerLinkRef;
import com.housingplatform.ledger.dto.LedgerOperationRef;
import com.housingplatform.ledger.dto.LedgerParty;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import com.housingplatform.ledger.service.Ledger;
import com.housingplatform.ledger.service.LedgerBookSource;
import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.ProductOrder.Party;
import com.housingplatform.market.domain.ProductOrder.PaymentMethod;
import com.housingplatform.market.domain.ProductOrder.RefundStatus;
import com.housingplatform.market.domain.ProductOrder.Status;
import com.housingplatform.market.domain.ProductOrderItem;
import com.housingplatform.market.repository.ProductOrderRepository;
import com.housingplatform.market.service.MarketLedgerBook;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class MarketLedgerBookImpl implements MarketLedgerBook, LedgerBookSource {

    private static final String SOURCE = "MARKET_ORDER";

    private final Ledger ledger;
    private final UserRepository users;
    private final ProductOrderRepository orders;

    @Override
    public void sync(ProductOrder o) {
        // One at a time: whether a refund comes out of held money or out of the seller's
        // proceeds depends on what is already recorded.
        for (LedgerPosting fact : facts(o)) {
            ledger.record(fact);
        }
    }

    @Override
    public String bookName() {
        return "Marketplace orders";
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPosting> expectedFacts() {
        List<ProductOrder> all = new ArrayList<>(orders.findAll());
        all.sort(
                Comparator.comparing(
                        ProductOrder::getCreatedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())));
        List<LedgerPosting> out = new ArrayList<>();
        all.forEach(o -> out.addAll(facts(o)));
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPosting> facts(ProductOrder o) {
        List<LedgerPosting> out = new ArrayList<>();
        if (o.getId() == null || o.getPaidAt() == null || o.getTotal() == null) {
            return out;
        }
        String key = SOURCE + ":" + o.getId();
        String settledKey = key + ":SETTLED";
        String refundKey = key + ":REFUND";
        MoneyChannel channel = channel(o);
        LedgerPosting.LedgerPostingBuilder base =
                LedgerPosting.builder()
                        .purpose(EntryPurpose.MARKET_ORDER)
                        .operation(
                                new LedgerOperationRef(
                                        OperationKind.MARKET_ORDER,
                                        o.getId(),
                                        o.getOrderNumber(),
                                        title(o)))
                        .links(links(o))
                        .currency(Currency.fromCode(o.getCurrency()))
                        .sourceType(SOURCE)
                        .sourceId(o.getId())
                        .orderReference(o.getOrderNumber())
                        .payer(buyer(o))
                        .payee(
                                o.getSeller() == null
                                        ? null
                                        : LedgerParty.organization(
                                                o.getSeller().getId(), o.getSeller().getName()));

        out.add(
                base.type(LedgerTypes.FUNDS_RECEIVED)
                        .idempotencyKey(key + ":RECEIVED")
                        .amount(o.getTotal())
                        // The seller's own VAT inside the total: reported, and theirs to pay.
                        .goodsVatAmount(o.getVatAmount())
                        .channel(channel)
                        .provider(
                                channel == MoneyChannel.GATEWAY
                                        ? o.getPaymentProvider().name()
                                        : null)
                        .externalReference(
                                o.getPaymentReference() != null
                                        ? o.getPaymentReference()
                                        : o.getTxRef())
                        .occurredAt(o.getPaidAt())
                        .description("Payment for order " + o.getOrderNumber())
                        .build());
        base.goodsVatAmount(null);

        BigDecimal refund = nz(o.getRefundAmount());
        // Only a buyer's own late cancellation leaves a share with the platform. After a dispute
        // the part that is not refunded is still the seller's and stays held for them.
        BigDecimal retained =
                o.getStatus() == Status.CANCELLED && o.getCancelledBy() == Party.BUYER
                        ? nz(o.getRetainedAmount())
                        : BigDecimal.ZERO;
        BigDecimal takenOut = refund.add(retained);
        boolean refundDecided =
                o.getRefundStatus() == RefundStatus.PENDING
                        || o.getRefundStatus() == RefundStatus.REFUNDED;
        // A refund decided before the sale settled comes out of the money held; one decided
        // after comes out of what the seller is owed. Once recorded, it stays what it was.
        String recordedRefund = ledger.recordedType(refundKey);
        boolean bySeller =
                recordedRefund != null
                        ? LedgerTypes.REFUND_OWED_BY_SELLER.equals(recordedRefund)
                        : ledger.isRecorded(settledKey);
        boolean refundedFromHeld = false;
        if (refundDecided && takenOut.signum() > 0) {
            if (bySeller) {
                out.add(
                        base.type(LedgerTypes.REFUND_OWED_BY_SELLER)
                                .idempotencyKey(refundKey)
                                .amount(refund)
                                .channel(null)
                                .provider(null)
                                .externalReference(null)
                                .occurredAt(null)
                                .description("Refund on completed order " + o.getOrderNumber())
                                .build());
            } else {
                refundedFromHeld = true;
                out.add(
                        base.type(LedgerTypes.REFUND_OWED)
                                .idempotencyKey(refundKey)
                                .amount(takenOut)
                                .retainedAmount(retained)
                                .channel(null)
                                .provider(null)
                                .externalReference(null)
                                .occurredAt(null)
                                .description("Refund on order " + o.getOrderNumber())
                                .build());
            }
            if (o.getRefundStatus() == RefundStatus.REFUNDED && refund.signum() > 0) {
                out.add(
                        base.type(LedgerTypes.REFUND_SENT)
                                .idempotencyKey(refundKey + ":SENT")
                                .amount(refund)
                                .retainedAmount(null)
                                .channel(
                                        channel == MoneyChannel.DIRECT_TO_SELLER
                                                ? MoneyChannel.DIRECT_TO_SELLER
                                                : MoneyChannel.BANK_TRANSFER)
                                .externalReference(o.getRefundReference())
                                .occurredAt(o.getRefundedAt())
                                .description("Refund sent for order " + o.getOrderNumber())
                                .build());
            }
        }

        if (o.getStatus() == Status.COMPLETED) {
            // What is still held: the total, less a refund taken out before completion.
            BigDecimal held = refundedFromHeld ? o.getTotal().subtract(takenOut) : o.getTotal();
            BigDecimal fee = nz(o.getFeeMarkupAmount()).add(nz(o.getFeeVatAmount())).min(held);
            out.add(
                    base.type(LedgerTypes.SALE_SETTLED)
                            .idempotencyKey(settledKey)
                            .amount(held)
                            .retainedAmount(null)
                            .feeAmount(fee)
                            .taxAmount(nz(o.getFeeVatAmount()).min(fee))
                            .directAmount(channel == MoneyChannel.DIRECT_TO_SELLER ? held : null)
                            .channel(null)
                            .provider(null)
                            .externalReference(null)
                            .occurredAt(o.getCompletedAt())
                            .description("Order completed: " + o.getOrderNumber())
                            .build());
        }
        return out;
    }

    /** Each listing on the order with what its lines came to, plus the quote, project and bill. */
    private static List<LedgerLinkRef> links(ProductOrder o) {
        Map<UUID, LedgerLinkRef> byListing = new LinkedHashMap<>();
        for (ProductOrderItem item : o.getItems()) {
            if (item.getListing() == null || item.getListing().getId() == null) {
                continue;
            }
            byListing.merge(
                    item.getListing().getId(),
                    new LedgerLinkRef(
                            LinkType.MARKET_LISTING,
                            item.getListing().getId(),
                            item.getTitle(),
                            nz(item.getLineTotal())),
                    (a, b) ->
                            new LedgerLinkRef(
                                    a.type(), a.refId(), a.label(), a.amount().add(b.amount())));
        }
        List<LedgerLinkRef> links = new ArrayList<>(byListing.values());
        if (o.getQuoteId() != null) {
            links.add(LedgerLinkRef.of(LinkType.QUOTE, o.getQuoteId(), null));
        }
        if (o.getProjectId() != null) {
            links.add(LedgerLinkRef.of(LinkType.PROJECT, o.getProjectId(), null));
        }
        if (o.getBoqId() != null) {
            links.add(LedgerLinkRef.of(LinkType.BOQ, o.getBoqId(), null));
        }
        return links;
    }

    private static String title(ProductOrder o) {
        if (o.getItems().isEmpty()) {
            return o.getOrderNumber();
        }
        String first = o.getItems().get(0).getTitle();
        return o.getItems().size() == 1 ? first : first + " +" + (o.getItems().size() - 1);
    }

    /** A transfer goes where the buyer said they sent it: to the seller unless they said not. */
    private static MoneyChannel channel(ProductOrder o) {
        if (o.collectedBySeller()) {
            return MoneyChannel.DIRECT_TO_SELLER;
        }
        return o.getPaymentMethod() == PaymentMethod.BANK_TRANSFER
                ? MoneyChannel.BANK_TRANSFER
                : MoneyChannel.GATEWAY;
    }

    private LedgerParty buyer(ProductOrder o) {
        if (o.getBuyerUserId() == null) {
            return LedgerParty.user(null, o.getContactPhone());
        }
        String name =
                users.findById(o.getBuyerUserId())
                        .map(
                                u ->
                                        ((u.getFirstName() == null ? "" : u.getFirstName())
                                                        + " "
                                                        + (u.getLastName() == null
                                                                ? ""
                                                                : u.getLastName()))
                                                .trim())
                        .filter(n -> !n.isEmpty())
                        .orElse(o.getContactPhone());
        return LedgerParty.user(o.getBuyerUserId(), name);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
