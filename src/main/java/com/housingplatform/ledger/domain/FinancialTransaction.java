package com.housingplatform.ledger.domain;

import com.housingplatform.shared.domain.Currency;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One movement of money, with the items that record it. Written once and never changed: a mistake
 * is corrected by a reversing transaction, which the database also enforces.
 */
@Entity
@Table(name = "ledger_transactions")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FinancialTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** The ledger's own number, shown to people: type short code, date, serial. */
    @Column(name = "reference_number", nullable = false, unique = true, length = 40)
    private String referenceNumber;

    /** The name of the {@code LedgerTransactionType} that produced the items. */
    @Column(nullable = false, length = 40)
    private String type;

    /** The sale or deal this transaction belongs to. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "operation_id", nullable = false)
    private LedgerOperation operation;

    /** What the money is for. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private EntryPurpose purpose;

    /** When the money moved, which can be earlier than when it was recorded. */
    @Column(name = "transaction_date", nullable = false)
    private LocalDateTime transactionDate;

    @Column(nullable = false, length = 500)
    private String description;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private Currency currency;

    /** The seller's own VAT inside the amount, for reporting; it is not posted apart. */
    @Column(name = "goods_vat_amount", precision = 19, scale = 2)
    private BigDecimal goodsVatAmount;

    /** The amount in the currency the price was set in, when it was paid in another. */
    @Column(name = "base_amount", precision = 19, scale = 2)
    private BigDecimal baseAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "base_currency", length = 3)
    private Currency baseCurrency;

    @Column(name = "exchange_rate", precision = 19, scale = 6)
    private BigDecimal exchangeRate;

    /** Makes recording the same fact twice a no-op. */
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 160)
    private String idempotencyKey;

    /** What the money was for in the module that reported it, for example PROPERTY_DEPOSIT. */
    @Column(name = "source_type", nullable = false, length = 40)
    private String sourceType;

    @Column(name = "source_id")
    private UUID sourceId;

    /** The order or reservation number a person would search for. */
    @Column(name = "order_reference", length = 80)
    private String orderReference;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private MoneyChannel channel;

    @Column(length = 30)
    private String provider;

    /** The provider's or the bank's reference. */
    @Column(name = "external_reference")
    private String externalReference;

    @Column(name = "payer_id")
    private UUID payerId;

    @Column(name = "payer_name")
    private String payerName;

    @Column(name = "payee_id")
    private UUID payeeId;

    @Column(name = "payee_name")
    private String payeeName;

    @Column(name = "related_transaction_id")
    private UUID relatedTransactionId;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private TransactionRelationship relationship;

    /** The signed-in person whose action caused it; null for a provider's notification. */
    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "transaction", cascade = CascadeType.PERSIST, fetch = FetchType.LAZY)
    @OrderBy("lineNumber ASC")
    @Builder.Default
    private List<FinancialTransactionItem> items = new ArrayList<>();
}
