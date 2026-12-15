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
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One account of one owner in one currency, with its running balance. The balance is positive on
 * the account's normal side: a debit raises an asset, a credit raises a liability or income.
 */
@Entity
@Table(
        name = "ledger_accounts",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uq_ledger_account",
                        columnNames = {"account_code", "owner_key", "currency"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FinancialAccount {

    /** The owner key of the platform's own accounts. */
    public static final String PLATFORM_KEY = "PLATFORM";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_code", nullable = false, length = 40)
    private AccountCode accountCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "owner_type", nullable = false, length = 20)
    private OwnerType ownerType;

    /** The owner's id as text, a provider's name, or {@link #PLATFORM_KEY}. */
    @Column(name = "owner_key", nullable = false, length = 64)
    private String ownerKey;

    /** The owner's name when the account was opened, for reading the books without a join. */
    @Column(name = "owner_name")
    private String ownerName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private Currency currency;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Version private Long version;

    /** Applies one item and returns the balance after it. */
    public BigDecimal apply(BigDecimal debit, BigDecimal credit) {
        BigDecimal delta =
                accountCode.isNormalDebit() ? debit.subtract(credit) : credit.subtract(debit);
        balance = balance.add(delta);
        return balance;
    }
}
