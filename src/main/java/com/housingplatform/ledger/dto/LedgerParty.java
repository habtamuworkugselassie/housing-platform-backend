package com.housingplatform.ledger.dto;

import com.housingplatform.ledger.domain.FinancialAccount;
import com.housingplatform.ledger.domain.OwnerType;
import java.util.UUID;

/**
 * Who an account belongs to.
 *
 * @param id the user's or the organization's id; null for the platform and for a provider
 * @param name shown in the books; for a provider it is also the key
 */
public record LedgerParty(OwnerType type, UUID id, String name) {

    public static final LedgerParty PLATFORM = new LedgerParty(OwnerType.PLATFORM, null, null);

    public static LedgerParty user(UUID id, String name) {
        return new LedgerParty(OwnerType.USER, id, name);
    }

    public static LedgerParty organization(UUID id, String name) {
        return new LedgerParty(OwnerType.ORGANIZATION, id, name);
    }

    public static LedgerParty provider(String name) {
        return new LedgerParty(OwnerType.PROVIDER, null, name == null ? "UNKNOWN" : name);
    }

    /** What tells this owner's account from another's. */
    public String key() {
        if (type == OwnerType.PLATFORM) {
            return FinancialAccount.PLATFORM_KEY;
        }
        if (id != null) {
            return id.toString();
        }
        return name == null || name.isBlank() ? "UNIDENTIFIED" : name;
    }
}
