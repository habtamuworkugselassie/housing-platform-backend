package com.housingplatform.visitor.service.impl;

import com.housingplatform.visitor.domain.VisitorRegistration;
import com.housingplatform.visitor.repository.VisitorRegistrationRepository;
import com.housingplatform.visitor.service.VisitorBadgeMailService;
import com.housingplatform.visitor.service.VisitorReminderJob;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** See {@link VisitorReminderJob}. */
@Component
@RequiredArgsConstructor
@Slf4j
public class VisitorReminderJobImpl implements VisitorReminderJob {

    private final VisitorRegistrationRepository repository;
    private final VisitorBadgeMailService mail;

    @Value("${app.visitor.reminder-from:2027-01-07}")
    private String reminderFrom;

    @Value("${app.visitor.reminder-until:2027-01-12}")
    private String reminderUntil;

    @Override
    @Scheduled(cron = "0 15 8-18 * * *", zone = "Africa/Addis_Ababa")
    public void run() {
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Addis_Ababa"));
        if (today.isBefore(LocalDate.parse(reminderFrom))
                || today.isAfter(LocalDate.parse(reminderUntil))) return;
        List<VisitorRegistration> due =
                repository.findTop200ByStatusAndReminderSentAtIsNullOrderByCreatedAtAsc(
                        VisitorRegistration.Status.REGISTERED);
        int sent = 0;
        for (VisitorRegistration v : due) {
            try {
                if (mail.sendReminder(v)) sent++;
            } catch (Exception e) {
                log.warn("Visitor reminder to {} failed: {}", v.getEmail(), e.getMessage());
            }
        }
        if (sent > 0) log.info("Sent {} visitor reminder(s)", sent);
    }
}
