package com.housingplatform.reservation.service;

import com.housingplatform.reservation.dto.PaymentAccount;
import java.util.List;

/** Where sponsors pay. One list, used by the emails; the brochure carries the same accounts. */
public final class SponsorshipPaymentDetails {
    private SponsorshipPaymentDetails() {}

    public static final List<PaymentAccount> ACCOUNTS =
            List.of(
                    new PaymentAccount(
                            "Commercial Bank of Ethiopia", "የኢትዮጵያ ንግድ ባንክ", "1000314847467"),
                    new PaymentAccount("Bank of Abyssinia", "አቢሲኒያ ባንክ", "58656283"),
                    new PaymentAccount("Awash Bank", "አዋሽ ባንክ", "01304814267901"),
                    new PaymentAccount(
                            "Cooperative Bank of Oromia", "የኦሮሚያ ህብረት ስራ ባንክ", "1062400139578"),
                    new PaymentAccount("Amhara Bank", "አማራ ባንክ", "9900003477154"),
                    new PaymentAccount("Dashen Bank", "ዳሽን ባንክ", "0264189810011"),
                    new PaymentAccount("Enat Bank", "እናት ባንክ", "0201124323140001"));

    public static final String PAYEE = "Dream Team Trading PLC";
}
