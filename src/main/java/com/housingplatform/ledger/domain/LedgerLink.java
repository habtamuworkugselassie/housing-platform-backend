package com.housingplatform.ledger.domain;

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
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One record an operation's money concerns: the property sold, each listing on an order, the tender
 * awarded. Written once with the operation.
 */
@Entity
@Table(
        name = "ledger_links",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uq_ledger_link",
                        columnNames = {"operation_id", "link_type", "ref_id"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LedgerLink {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "operation_id", nullable = false)
    private LedgerOperation operation;

    @Enumerated(EnumType.STRING)
    @Column(name = "link_type", nullable = false, length = 30)
    private LinkType linkType;

    @Column(name = "ref_id", nullable = false)
    private UUID refId;

    /** The record's name when it was linked, so the books read without a join. */
    @Column(length = 255)
    private String label;

    /** The part of the operation's value that is this record's, where it is known. */
    @Column(precision = 19, scale = 2)
    private BigDecimal amount;
}
