package com.housingplatform.purchase.service.impl;

import com.housingplatform.purchase.dto.CancellationTerms;
import com.housingplatform.purchase.service.SaleCancellationSettings;
import com.housingplatform.shared.domain.SiteSetting;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.repository.SiteSettingRepository;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the cancellation terms in site settings so a super admin can change them live. */
@Service
@RequiredArgsConstructor
public class SaleCancellationSettingsImpl implements SaleCancellationSettings {

    static final String PERCENT_KEY = "sales.cancellation.buyerRefundPercent";
    static final String DAYS_KEY = "sales.cancellation.coolingOffDays";

    private final SiteSettingRepository settings;

    @Override
    @Transactional(readOnly = true)
    public CancellationTerms get() {
        return new CancellationTerms(
                read(PERCENT_KEY, DEFAULT_REFUND_PERCENT),
                read(DAYS_KEY, BigDecimal.valueOf(DEFAULT_COOLING_OFF_DAYS)).intValue());
    }

    @Override
    @Transactional
    public CancellationTerms set(BigDecimal buyerRefundPercent, Integer coolingOffDays) {
        if (buyerRefundPercent == null
                || buyerRefundPercent.signum() < 0
                || buyerRefundPercent.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BusinessException("The refund percentage must be between 0 and 100");
        }
        if (coolingOffDays == null || coolingOffDays < 0 || coolingOffDays > 60) {
            throw new BusinessException("The cooling-off period must be between 0 and 60 days");
        }
        write(PERCENT_KEY, buyerRefundPercent.stripTrailingZeros().toPlainString());
        write(DAYS_KEY, String.valueOf(coolingOffDays));
        return get();
    }

    private BigDecimal read(String key, BigDecimal fallback) {
        return settings.findById(key)
                .map(SiteSetting::getSettingValue)
                .map(
                        v -> {
                            try {
                                BigDecimal b = new BigDecimal(v.trim());
                                return b.signum() < 0 ? fallback : b;
                            } catch (NumberFormatException e) {
                                return fallback;
                            }
                        })
                .orElse(fallback);
    }

    private void write(String key, String value) {
        SiteSetting s =
                settings.findById(key)
                        .orElseGet(() -> SiteSetting.builder().settingKey(key).build());
        s.setSettingValue(value);
        settings.save(s);
    }
}
