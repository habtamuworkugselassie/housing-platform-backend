package com.housingplatform.purchase.service.impl;

import com.housingplatform.purchase.dto.FeeQuote;
import com.housingplatform.purchase.dto.FeeRates;
import com.housingplatform.purchase.service.PurchaseFeeSettings;
import com.housingplatform.shared.domain.SiteSetting;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.repository.SiteSettingRepository;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** See {@link PurchaseFeeSettings}. */
@Component
@RequiredArgsConstructor
public class PurchaseFeeSettingsImpl implements PurchaseFeeSettings {

    static final String MARKUP_KEY = "purchase.fees.markupPercent";
    static final String VAT_KEY = "purchase.fees.vatRate";

    /** Ethiopian standard VAT rate; admins can change it. */
    static final BigDecimal DEFAULT_VAT = new BigDecimal("15");

    private final SiteSettingRepository settings;

    @Override
    @Transactional(readOnly = true)
    public FeeRates rates() {
        return new FeeRates(number(MARKUP_KEY, BigDecimal.ZERO), number(VAT_KEY, DEFAULT_VAT));
    }

    @Override
    @Transactional
    public FeeRates set(BigDecimal markupPercent, BigDecimal vatRate) {
        put(MARKUP_KEY, markupPercent);
        put(VAT_KEY, vatRate);
        return rates();
    }

    @Override
    @Transactional(readOnly = true)
    public FeeQuote quote(BigDecimal price) {
        return PurchaseFeeSettings.quote(price, rates());
    }

    private BigDecimal number(String key, BigDecimal fallback) {
        return settings.findById(key)
                .map(SiteSetting::getSettingValue)
                .map(
                        v -> {
                            try {
                                return new BigDecimal(v.trim());
                            } catch (NumberFormatException e) {
                                return null;
                            }
                        })
                .orElse(fallback);
    }

    private void put(String key, BigDecimal value) {
        if (value == null) {
            return;
        }
        if (value.signum() < 0 || value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BusinessException("Rates must be between 0 and 100 percent");
        }
        SiteSetting s =
                settings.findById(key)
                        .orElseGet(() -> SiteSetting.builder().settingKey(key).build());
        s.setSettingValue(value.stripTrailingZeros().toPlainString());
        settings.save(s);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
