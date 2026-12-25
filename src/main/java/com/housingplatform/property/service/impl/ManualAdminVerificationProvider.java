package com.housingplatform.property.service.impl;

import com.housingplatform.property.domain.PropertyVerification;
import com.housingplatform.property.service.PropertyVerificationProvider;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** The reviewers check the case by hand. Covers every place and is asked last. */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class ManualAdminVerificationProvider implements PropertyVerificationProvider {

    public static final String CODE = "MANUAL_ADMIN";

    @Override
    public String providerCode() {
        return CODE;
    }

    @Override
    public PropertyVerification.Method method() {
        return PropertyVerification.Method.MANUAL;
    }

    @Override
    public boolean supports(String jurisdictionCode) {
        return true;
    }

    @Override
    public CheckResult verify(PropertyVerification verification) {
        return CheckResult.manual("Checked by the platform's reviewers.");
    }
}
