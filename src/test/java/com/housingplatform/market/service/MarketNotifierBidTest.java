package com.housingplatform.market.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationContact;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.service.impl.MarketNotifierImpl;
import com.housingplatform.notification.domain.Notification;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.shared.mail.BrandedMail;
import com.housingplatform.shared.mail.BrandedMailSender;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/** The company that posted a tender hears about a new bid by email as well as in the app. */
@ExtendWith(MockitoExtension.class)
class MarketNotifierBidTest {

    @Mock private NotificationRepository notifications;
    @Mock private UserRepository users;
    @Mock private BrandedMailSender mailer;
    @InjectMocks private MarketNotifierImpl notifier;

    private Organization developer;
    private Organization bidder;
    private Tender tender;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(notifier, "frontendBaseUrl", "https://ethiobuildconnect.et/");
        developer = Organization.builder().name("Sunrise Developers").build();
        developer.setId(UUID.randomUUID());
        developer.setContact(
                OrganizationContact.builder()
                        .organization(developer)
                        .email("tenders@sunrise.example")
                        .build());
        bidder = Organization.builder().name("Abay Contractors").build();
        bidder.setId(UUID.randomUUID());
        tender = new Tender();
        tender.setId(UUID.randomUUID());
        tender.setReference("TND-2026-0042");
        tender.setTitle("Block B structural works");
        tender.setDeveloper(developer);
        tender.setOpeningAt(LocalDateTime.of(2026, 12, 20, 10, 0));
        User member = new User();
        member.setId(UUID.randomUUID());
        member.setEmail("pm@sunrise.example");
        when(users.findByOrganizationId(developer.getId())).thenReturn(List.of(member));
    }

    @Test
    void aNewBidEmailsThePostingCompanyWithoutRevealingTheSealedAmount() {
        when(mailer.configured()).thenReturn(true);

        notifier.bidReceived(tender, bidder);

        ArgumentCaptor<BrandedMail> sent = ArgumentCaptor.forClass(BrandedMail.class);
        verify(mailer).sendLater(sent.capture());
        BrandedMail mail = sent.getValue();
        // The company's contact address and its members, each once.
        assertThat(mail.getTo())
                .containsExactlyInAnyOrder("tenders@sunrise.example", "pm@sunrise.example");
        assertThat(mail.getSubject()).isEqualTo("New bid on TND-2026-0042 - Ethio Build Connect");
        assertThat(mail.getParagraphs())
                .singleElement()
                .asString()
                .contains("Abay Contractors")
                .contains("Block B structural works")
                // Stored as 10:00 UTC; the email reads in Addis Ababa time and says so.
                .contains("20 December 2026 at 13:00 (Addis Ababa time)")
                .doesNotContain("ETB");
        assertThat(mail.getCtaLabel()).isEqualTo("View the tender");
        assertThat(mail.getCtaUrl())
                .isEqualTo("https://ethiobuildconnect.et/workspace/my-tenders/" + tender.getId());
        // The in-app notification still goes to the member.
        verify(notifications, times(1)).save(any(Notification.class));
    }

    @Test
    void withoutMailConfiguredTheBidIsStillAnnouncedInTheApp() {
        when(mailer.configured()).thenReturn(false);

        notifier.bidReceived(tender, bidder);

        verify(mailer, never()).sendLater(any());
        verify(notifications, times(1)).save(any(Notification.class));
    }
}
