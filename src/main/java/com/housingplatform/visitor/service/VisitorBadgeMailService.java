package com.housingplatform.visitor.service;

import com.housingplatform.shared.mail.BrandedMail;
import com.housingplatform.visitor.domain.VisitorRegistration;

/** Emails the badge (QR inline) after a registration is committed; failures are only logged. */
public interface VisitorBadgeMailService {

    String badgeUrl(VisitorRegistration v);

    void sendBadge(VisitorRegistration v);

    /** The pre-expo reminder: same badge, different words. Marks the row once sent. */
    boolean sendReminder(VisitorRegistration v);

    BrandedMail reminder(VisitorRegistration v);

    BrandedMail build(VisitorRegistration v);
}
