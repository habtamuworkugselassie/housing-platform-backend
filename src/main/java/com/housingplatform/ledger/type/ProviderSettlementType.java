package com.housingplatform.ledger.type;

import com.housingplatform.ledger.domain.AccountCode;
import com.housingplatform.ledger.domain.EntryPurpose;
import com.housingplatform.ledger.domain.TypeFamily;
import com.housingplatform.ledger.dto.LedgerLine;
import com.housingplatform.ledger.dto.LedgerParty;
import com.housingplatform.ledger.dto.LedgerPosting;
import com.housingplatform.ledger.dto.LedgerTypes;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * A payment provider pays what it collected into the platform's bank: the provider owes less, the
 * bank holds more, and what the provider kept is a cost.
 */
@Component
public class ProviderSettlementType implements LedgerTransactionType {

    @Override
    public String name() {
        return LedgerTypes.PROVIDER_SETTLEMENT;
    }

    @Override
    public String shortCode() {
        return "PS";
    }

    @Override
    public String title() {
        return "Provider paid out to the bank";
    }

    @Override
    public TypeFamily family() {
        return TypeFamily.PROVIDER_AND_BANK;
    }

    @Override
    public List<LedgerLine> lines(LedgerPosting p) {
        return List.of(
                LedgerLine.debit(
                        AccountCode.PLATFORM_BANK,
                        null,
                        p.amount().subtract(p.fee()),
                        "Received from the provider"),
                LedgerLine.debit(
                                AccountCode.PROVIDER_CHARGES, null, p.fee(), "Kept by the provider")
                        .as(EntryPurpose.PROVIDER_CHARGES),
                LedgerLine.credit(
                        AccountCode.GATEWAY_CLEARING,
                        LedgerParty.provider(p.provider()),
                        p.amount(),
                        "Settled"));
    }
}
