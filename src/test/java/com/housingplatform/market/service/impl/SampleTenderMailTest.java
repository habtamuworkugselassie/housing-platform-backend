package com.housingplatform.market.service.impl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.domain.TenderBid;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.shared.mail.BrandedMailSender;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A sample tender shows how tenders look. The companies it would reach are real: no email. */
class SampleTenderMailTest {

    private final NotificationRepository notifications = mock(NotificationRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final BrandedMailSender mailer = mock(BrandedMailSender.class);
    private final MarketNotifierImpl notifier =
            new MarketNotifierImpl(notifications, users, mailer);

    private Organization company(String name) {
        Organization o = new Organization();
        o.setId(UUID.randomUUID());
        o.setName(name);
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setEmail(name.toLowerCase().replace(' ', '.') + "@example.et");
        when(users.findByOrganizationId(o.getId())).thenReturn(List.of(u));
        return o;
    }

    private Tender tender(boolean sample) {
        Tender t = new Tender();
        t.setId(UUID.randomUUID());
        t.setReference(sample ? "TND-2026-SMP01" : "TND-2026-000001");
        t.setTitle("Structural frame");
        t.setDeveloper(company("Ayat Real Estate"));
        t.setSubmissionDeadline(LocalDateTime.now().plusDays(7));
        t.setOpeningAt(LocalDateTime.now().plusDays(7));
        t.setSample(sample);
        return t;
    }

    @Test
    void aSampleTenderSendsNoEmailWhateverHappensToIt() {
        when(mailer.configured()).thenReturn(true);
        Tender t = tender(true);
        Organization bidder = company("Gemshu Beyene Construction");

        notifier.tenderInvitation(t, bidder);
        notifier.tenderReopened(t, bidder);
        notifier.tenderReminder(t, bidder);
        notifier.bidReceived(t, bidder);
        notifier.tenderOpened(t, 2);
        notifier.bidOutcome(t, bidder, TenderBid.Status.REJECTED, "another bid was chosen");

        verify(mailer, never()).sendLater(any());
    }

    @Test
    void aRealTenderStillSendsItsEmails() {
        when(mailer.configured()).thenReturn(true);
        Tender t = tender(false);
        Organization bidder = company("Gemshu Beyene Construction");

        notifier.tenderInvitation(t, bidder);
        notifier.tenderReopened(t, bidder);

        verify(mailer, times(2)).sendLater(any());
    }
}
