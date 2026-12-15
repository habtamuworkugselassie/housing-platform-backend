package com.housingplatform.ledger.domain;

import com.housingplatform.shared.domain.Currency;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * An entry finance wants in the ledger. One person prepares it; a different person approves it, and
 * only then is the transaction posted. Unlike the ledger itself, a request changes: it is decided
 * once.
 */
@Entity
@Table(name = "ledger_journal_requests")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class JournalRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private JournalKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private JournalStatus status;

    @Column(precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(length = 3)
    private Currency currency;

    /** What a provider kept from a payout. */
    @Column(name = "fee_amount", precision = 19, scale = 2)
    private BigDecimal feeAmount;

    @Column(length = 30)
    private String provider;

    /** The seller paid out to, or the sponsor who paid. */
    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", length = 20)
    private OwnerType partyType;

    @Column(name = "party_id")
    private UUID partyId;

    @Column(name = "party_name")
    private String partyName;

    /** The bank's or the provider's reference of the money movement. */
    @Column(name = "external_reference")
    private String externalReference;

    @Column(name = "occurred_on")
    private LocalDate occurredOn;

    @Column(length = 1000)
    private String note;

    /** The lines of a manual entry, as JSON. */
    @Column(name = "lines_json", columnDefinition = "TEXT")
    private String linesJson;

    /** The transaction a reversal undoes. */
    @Column(name = "target_transaction_id")
    private UUID targetTransactionId;

    /** The sale the entry belongs to, when it belongs to one. */
    @Enumerated(EnumType.STRING)
    @Column(name = "operation_kind", length = 30)
    private OperationKind operationKind;

    @Column(name = "operation_subject_id")
    private UUID operationSubjectId;

    @Column(name = "operation_reference", length = 80)
    private String operationReference;

    @Column(name = "operation_title")
    private String operationTitle;

    /** Set by a module that proposes entries itself, so the same one is proposed once. */
    @Column(name = "request_key", unique = true, length = 160)
    private String requestKey;

    /** Null when the system proposed it from another screen's data. */
    @Column(name = "prepared_by")
    private UUID preparedBy;

    @Column(name = "prepared_by_name")
    private String preparedByName;

    @Column(name = "prepared_at", nullable = false)
    private LocalDateTime preparedAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_by_name")
    private String decidedByName;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "decision_note", length = 1000)
    private String decisionNote;

    @Column(name = "posted_transaction_id")
    private UUID postedTransactionId;

    @Version private Long version;
}
