package com.housingplatform.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * The sale or deal that money belongs to: one property order, one marketplace order, one
 * sponsorship reservation, one tender, one loan. Every transaction belongs to one, so everything
 * about a sale is found together, and the records it concerns are linked to it once.
 */
@Entity
@Table(
        name = "ledger_operations",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uq_ledger_operation",
                        columnNames = {"kind", "subject_key"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LedgerOperation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OperationKind kind;

    /** The order's, reservation's or tender's id as text; a name for a finance entry. */
    @Column(name = "subject_key", nullable = false, length = 80)
    private String subjectKey;

    @Column(name = "subject_id")
    private UUID subjectId;

    /** The number a person would search for. */
    @Column(length = 80)
    private String reference;

    @Column(length = 255)
    private String title;

    @Column(name = "buyer_id")
    private UUID buyerId;

    @Column(name = "buyer_name")
    private String buyerName;

    @Column(name = "seller_id")
    private UUID sellerId;

    @Column(name = "seller_name")
    private String sellerName;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private LocalDateTime openedAt;
}
