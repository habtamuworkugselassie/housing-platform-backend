package com.housingplatform.purchase.service.impl;

import com.housingplatform.identity.repository.OrganizationRepository;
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
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.repository.PropertyRepository;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder.PurchaseOrderStatus;
import com.housingplatform.purchase.domain.PurchaseBalancePayment;
import com.housingplatform.purchase.domain.PurchaseBalancePayment.Channel;
import com.housingplatform.purchase.domain.PurchaseBalancePayment.Purpose;
import com.housingplatform.purchase.domain.PurchaseBalancePayment.Status;
import com.housingplatform.purchase.domain.PurchaseDeposit;
import com.housingplatform.purchase.domain.PurchaseDeposit.DepositStatus;
import com.housingplatform.purchase.domain.PurchaseOrderFinancing;
import com.housingplatform.purchase.repository.PropertyPurchaseOrderRepository;
import com.housingplatform.purchase.repository.PurchaseBalancePaymentRepository;
import com.housingplatform.purchase.service.PurchaseLedgerBook;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class PurchaseLedgerBookImpl implements PurchaseLedgerBook, LedgerBookSource {

    private static final String DEPOSIT = "PROPERTY_DEPOSIT";
    private static final String BALANCE = "PROPERTY_BALANCE";
    private static final String FEE = "PROPERTY_FEE";
    private static final String LOAN = "PROPERTY_LOAN";
    private static final String SALE = "PROPERTY_SALE";

    /** A deposit in any of these states was paid at some point. */
    public static final Set<DepositStatus> DEPOSIT_RECEIVED =
            EnumSet.of(
                    DepositStatus.PAID,
                    DepositStatus.REFUND_PENDING,
                    DepositStatus.REFUNDED,
                    DepositStatus.FORFEITED);

    /** A payment in any of these states was received at some point. */
    public static final Set<Status> PAYMENT_RECEIVED =
            EnumSet.of(Status.PAID, Status.REFUND_PENDING, Status.REFUNDED);

    private final Ledger ledger;
    private final PurchaseBalancePaymentRepository payments;
    private final PropertyPurchaseOrderRepository orders;
    private final PropertyRepository properties;
    private final UserRepository users;
    private final OrganizationRepository organizations;

    @Override
    public void sync(PropertyPurchaseOrder order) {
        facts(order).forEach(ledger::record);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPosting> facts(PropertyPurchaseOrder order) {
        List<LedgerPosting> out = new ArrayList<>();
        Sale sale = sale(order);
        deposit(order, sale, out);
        List<PurchaseBalancePayment> all =
                payments.findByPurchaseOrderIdOrderByCreatedAtAsc(order.getId());
        for (PurchaseBalancePayment p : all) {
            payment(order, p, sale, out);
        }
        if (order.getStatus() == PurchaseOrderStatus.COMPLETED) {
            settle(order, all, sale, out);
        }
        return out;
    }

    @Override
    public String bookName() {
        return "Property sales";
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerPosting> expectedFacts() {
        List<PropertyPurchaseOrder> all = new ArrayList<>(orders.findAll());
        all.sort(
                Comparator.comparing(
                        PropertyPurchaseOrder::getCreatedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())));
        List<LedgerPosting> out = new ArrayList<>();
        all.forEach(o -> out.addAll(facts(o)));
        return out;
    }

    // ------------------------------------------------------------------ deposit

    private void deposit(PropertyPurchaseOrder order, Sale sale, List<LedgerPosting> out) {
        PurchaseDeposit d = order.getDeposit();
        if (d == null) {
            return;
        }
        String key = DEPOSIT + ":" + d.getId();
        LedgerPosting.LedgerPostingBuilder base =
                sale.posting(EntryPurpose.PROPERTY_RESERVATION)
                        .currency(d.getCurrency())
                        .sourceType(DEPOSIT)
                        .sourceId(d.getId());
        if (d.getStatus() == DepositStatus.WAIVED) {
            // No money moved; the books still say that a deposit of this size was let go.
            out.add(
                    base.type(LedgerTypes.DEPOSIT_WAIVED)
                            .idempotencyKey(key + ":WAIVED")
                            .amount(d.getAmount())
                            .actorUserId(d.getWaivedByUserId())
                            .description(
                                    "Deposit waived on "
                                            + order.getOrderNumber()
                                            + (d.getWaiveReason() == null
                                                    ? ""
                                                    : ": " + d.getWaiveReason()))
                            .build());
            return;
        }
        if (!DEPOSIT_RECEIVED.contains(d.getStatus())) {
            return;
        }
        out.add(
                base.type(LedgerTypes.FUNDS_RECEIVED)
                        .idempotencyKey(key + ":RECEIVED")
                        .amount(d.getAmount())
                        // A deposit paid in another currency keeps what it stood for and the rate.
                        .baseAmount(d.getBaseAmount())
                        .baseCurrency(d.getBaseCurrency())
                        .exchangeRate(d.getExchangeRate())
                        .channel(MoneyChannel.GATEWAY)
                        .provider(d.getPaymentProvider().name())
                        .externalReference(
                                d.getProviderReference() != null
                                        ? d.getProviderReference()
                                        : d.getTxRef())
                        .occurredAt(d.getPaidAt())
                        .description("Reservation deposit for " + order.getOrderNumber())
                        .build());
        if (d.getStatus() == DepositStatus.PAID) {
            return;
        }
        // The order closed: the deposit is owed back, less what the terms keep.
        BigDecimal retained =
                d.getStatus() == DepositStatus.FORFEITED
                        ? d.getAmount()
                        : d.getRetainedAmount() == null ? BigDecimal.ZERO : d.getRetainedAmount();
        out.add(
                base.type(LedgerTypes.REFUND_OWED)
                        .idempotencyKey(key + ":CLOSED")
                        .amount(d.getAmount())
                        .retainedAmount(retained)
                        .baseAmount(null)
                        .baseCurrency(null)
                        .exchangeRate(null)
                        .channel(null)
                        .provider(null)
                        .externalReference(null)
                        .occurredAt(null)
                        .description("Deposit released on " + order.getOrderNumber())
                        .build());
        if (d.getStatus() == DepositStatus.REFUNDED) {
            out.add(
                    base.type(LedgerTypes.REFUND_SENT)
                            .idempotencyKey(key + ":REFUND_SENT")
                            .amount(d.getAmount().subtract(retained))
                            .retainedAmount(null)
                            .channel(MoneyChannel.BANK_TRANSFER)
                            .externalReference(d.getRefundReference())
                            .occurredAt(d.getRefundedAt())
                            .description("Deposit refund for " + order.getOrderNumber())
                            .build());
        }
    }

    // ------------------------------------------------------------------ balance and fees

    private void payment(
            PropertyPurchaseOrder order,
            PurchaseBalancePayment p,
            Sale sale,
            List<LedgerPosting> out) {
        if (!PAYMENT_RECEIVED.contains(p.getStatus())) {
            return;
        }
        boolean fee = p.getPurpose() == Purpose.FEES;
        String source = fee ? FEE : BALANCE;
        String key = source + ":" + p.getId();
        BigDecimal tax = fee ? vatInside(order, p.getAmount()) : null;
        LedgerPosting.LedgerPostingBuilder base =
                sale.posting(fee ? EntryPurpose.SERVICE_FEE : EntryPurpose.PROPERTY_PURCHASE)
                        .currency(p.getCurrency())
                        .sourceType(source)
                        .sourceId(p.getId())
                        .amount(p.getAmount())
                        .taxAmount(tax);
        out.add(
                base.type(fee ? LedgerTypes.FEE_RECEIVED : LedgerTypes.FUNDS_RECEIVED)
                        .idempotencyKey(key + ":RECEIVED")
                        .channel(channel(p))
                        .provider(
                                p.getChannel() == Channel.ONLINE
                                        ? p.getPaymentProvider().name()
                                        : null)
                        .externalReference(
                                p.getProviderReference() != null
                                        ? p.getProviderReference()
                                        : p.getReference() != null
                                                ? p.getReference()
                                                : p.getTxRef())
                        .occurredAt(p.getPaidAt())
                        .description(
                                (fee ? "Service fee for " : "Balance payment for ")
                                        + order.getOrderNumber())
                        .build());
        if (p.getStatus() == Status.PAID) {
            return;
        }
        out.add(
                base.type(fee ? LedgerTypes.FEE_REFUND_OWED : LedgerTypes.REFUND_OWED)
                        .idempotencyKey(key + ":CLOSED")
                        .channel(null)
                        .provider(null)
                        .externalReference(null)
                        .occurredAt(null)
                        .description("Payment released on " + order.getOrderNumber())
                        .build());
        if (p.getStatus() == Status.REFUNDED) {
            out.add(
                    base.type(LedgerTypes.REFUND_SENT)
                            .idempotencyKey(key + ":REFUND_SENT")
                            .taxAmount(null)
                            .channel(refundChannel(p))
                            .externalReference(p.getNote())
                            .occurredAt(null)
                            .description("Payment refund for " + order.getOrderNumber())
                            .build());
        }
    }

    // ------------------------------------------------------------------ completion

    /**
     * On completion everything held for the sale is the seller's. The reservation deposit and the
     * balance are settled separately, so each keeps its own purpose in the books. The part a bank
     * financed never passes through the platform: it is recorded as paid by the bank to the seller,
     * so the sale adds up to the price.
     */
    private void settle(
            PropertyPurchaseOrder order,
            List<PurchaseBalancePayment> all,
            Sale sale,
            List<LedgerPosting> out) {
        PurchaseDeposit d = order.getDeposit();
        if (d != null && d.getStatus() == DepositStatus.PAID) {
            out.add(
                    settled(
                            order,
                            sale,
                            EntryPurpose.PROPERTY_RESERVATION,
                            d.getCurrency(),
                            d.getAmount(),
                            null));
        }
        Map<Currency, BigDecimal> held = new EnumMap<>(Currency.class);
        Map<Currency, BigDecimal> direct = new EnumMap<>(Currency.class);
        for (PurchaseBalancePayment p : all) {
            if (p.getStatus() != Status.PAID || p.getPurpose() != Purpose.BALANCE) {
                continue;
            }
            held.merge(p.getCurrency(), p.getAmount(), BigDecimal::add);
            if (p.collectedBySeller()) {
                direct.merge(p.getCurrency(), p.getAmount(), BigDecimal::add);
            }
        }
        BigDecimal financed = PurchaseBalanceServiceImpl.loan(order);
        if (financed.signum() > 0) {
            PurchaseOrderFinancing f = order.getFinancing();
            out.add(
                    sale.posting(EntryPurpose.LOAN)
                            .type(LedgerTypes.FINANCED_BY_BANK)
                            .idempotencyKey(LOAN + ":" + order.getId() + ":FINANCED")
                            .amount(financed)
                            .currency(order.getCurrency())
                            .sourceType(LOAN)
                            .sourceId(f.getLoanApplicationId())
                            .channel(MoneyChannel.DIRECT_TO_SELLER)
                            .description("Financed by the bank for " + order.getOrderNumber())
                            .build());
            held.merge(order.getCurrency(), financed, BigDecimal::add);
            direct.merge(order.getCurrency(), financed, BigDecimal::add);
        }
        held.forEach(
                (currency, amount) ->
                        out.add(
                                settled(
                                        order,
                                        sale,
                                        EntryPurpose.PROPERTY_PURCHASE,
                                        currency,
                                        amount,
                                        direct.get(currency))));
    }

    private LedgerPosting settled(
            PropertyPurchaseOrder order,
            Sale sale,
            EntryPurpose purpose,
            Currency currency,
            BigDecimal amount,
            BigDecimal direct) {
        return sale.posting(purpose)
                .type(LedgerTypes.SALE_SETTLED)
                .idempotencyKey(SALE + ":" + order.getId() + ":SETTLED:" + purpose + ":" + currency)
                .amount(amount)
                .directAmount(direct)
                .currency(currency)
                .sourceType(SALE)
                .sourceId(order.getId())
                .externalReference(order.getPaymentReference())
                .description("Sale completed: " + order.getOrderNumber())
                .build();
    }

    // ------------------------------------------------------------------ the sale and its links

    /** What every posting of one order shares: the operation, its links, buyer and seller. */
    private record Sale(
            LedgerOperationRef operation,
            List<LedgerLinkRef> links,
            LedgerParty buyer,
            LedgerParty seller,
            String orderNumber) {

        LedgerPosting.LedgerPostingBuilder posting(EntryPurpose purpose) {
            return LedgerPosting.builder()
                    .purpose(purpose)
                    .operation(operation)
                    .links(links)
                    .orderReference(orderNumber)
                    .payer(buyer)
                    .payee(seller);
        }
    }

    private Sale sale(PropertyPurchaseOrder order) {
        List<LedgerLinkRef> links = new ArrayList<>();
        String title = order.getOrderNumber();
        Property property =
                order.getPropertyId() == null
                        ? null
                        : properties.findById(order.getPropertyId()).orElse(null);
        if (order.getPropertyId() != null) {
            links.add(
                    new LedgerLinkRef(
                            LinkType.PROPERTY,
                            order.getPropertyId(),
                            property == null ? null : property.getTitle(),
                            order.getListedPrice()));
        }
        if (property != null) {
            title = property.getTitle();
            if (property.getBuilding() != null) {
                links.add(
                        LedgerLinkRef.of(
                                LinkType.BUILDING,
                                property.getBuilding().getId(),
                                property.getBuilding().getName()));
            }
        }
        if (order.getAgentId() != null) {
            links.add(LedgerLinkRef.of(LinkType.AGENT, order.getAgentId(), null));
        }
        PurchaseOrderFinancing f = order.getFinancing();
        if (f != null && f.getLoanApplicationId() != null) {
            links.add(
                    LedgerLinkRef.of(
                            LinkType.LOAN_APPLICATION,
                            f.getLoanApplicationId(),
                            "Loan for " + order.getOrderNumber()));
        }
        return new Sale(
                new LedgerOperationRef(
                        OperationKind.PROPERTY_SALE, order.getId(), order.getOrderNumber(), title),
                links,
                buyer(order),
                seller(order),
                order.getOrderNumber());
    }

    // ------------------------------------------------------------------ helpers

    /** The VAT share of a fee payment, in the proportion the order's fee is made of. */
    private static BigDecimal vatInside(PropertyPurchaseOrder order, BigDecimal amount) {
        BigDecimal fees = order.feesDue();
        BigDecimal vat = order.getFeeVatAmount();
        if (vat == null || vat.signum() <= 0 || fees.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return amount.multiply(vat).divide(fees, 2, RoundingMode.HALF_UP).min(amount);
    }

    /** A transfer goes where the buyer said they sent it: to the seller unless they said not. */
    private static MoneyChannel channel(PurchaseBalancePayment p) {
        if (p.collectedBySeller()) {
            return MoneyChannel.DIRECT_TO_SELLER;
        }
        return p.getChannel() == Channel.ONLINE ? MoneyChannel.GATEWAY : MoneyChannel.BANK_TRANSFER;
    }

    /** The platform refunds by transfer; money the seller collected is the seller's to return. */
    private static MoneyChannel refundChannel(PurchaseBalancePayment p) {
        return p.collectedBySeller() ? MoneyChannel.DIRECT_TO_SELLER : MoneyChannel.BANK_TRANSFER;
    }

    private LedgerParty buyer(PropertyPurchaseOrder order) {
        String name =
                users.findById(order.getBuyerId())
                        .map(
                                u ->
                                        ((u.getFirstName() == null ? "" : u.getFirstName())
                                                        + " "
                                                        + (u.getLastName() == null
                                                                ? ""
                                                                : u.getLastName()))
                                                .trim())
                        .filter(n -> !n.isEmpty())
                        .orElse(order.getContactPhone());
        return LedgerParty.user(order.getBuyerId(), name);
    }

    private LedgerParty seller(PropertyPurchaseOrder order) {
        if (order.getRealEstateCompanyId() == null) {
            return null;
        }
        return LedgerParty.organization(
                order.getRealEstateCompanyId(),
                organizations
                        .findById(order.getRealEstateCompanyId())
                        .map(o -> o.getName())
                        .orElse(null));
    }
}
