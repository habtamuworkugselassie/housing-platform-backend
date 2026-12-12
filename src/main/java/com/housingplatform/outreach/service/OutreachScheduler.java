package com.housingplatform.outreach.service;

import com.housingplatform.outreach.domain.OutreachContact;
import com.housingplatform.outreach.domain.OutreachSettings;
import com.housingplatform.outreach.dto.MailReply;
import com.housingplatform.outreach.dto.OutreachDtos.Stats;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Drives the automatic part of the sequence: sends due first emails and follow-ups inside the
 * working window under the daily and hourly caps, and checks the reply-to mailbox for answers and
 * opt-outs. Deliberately slow and small: this is one-to-one business mail, not a blast.
 */
public interface OutreachScheduler {

    void tick();

    /** Moves up to {@code n} NEW contacts into the queue so the tick can send them. */
    void promoteNew(int n);

    void sendStep(OutreachContact c, int step) throws Exception;

    void syncReplies();

    /** Any message from the contact since our last email counts as a reply, or an opt-out. */
    void syncOne(OutreachContact c) throws Exception;

    void applyReplies(OutreachContact c, List<MailReply> found);

    /** A contact whose email (or company domain) registered interest on the portal is done. */
    void markRegistered();

    Stats stats();

    boolean insideSendWindow(OutreachSettings cfg);

    static LocalDateTime addBusinessDays(LocalDateTime from, int days) {
        LocalDate d = from.toLocalDate();
        int added = 0;
        while (added < days) {
            d = d.plusDays(1);
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY)
                added++;
        }
        return d.atTime(from.toLocalTime());
    }
}
