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
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.QuoteRequest;
import com.housingplatform.market.service.impl.MarketNotifierImpl;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.shared.mail.BrandedMail;
import com.housingplatform.shared.mail.BrandedMailSender;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/** A price request is emailed to the seller and the requester gets a receipt by email too. */
@ExtendWith(MockitoExtension.class)
class MarketNotifierQuoteMailTest {

    @Mock private NotificationRepository notifications;
    @Mock private UserRepository users;
    @Mock private BrandedMailSender mailer;
    @InjectMocks private MarketNotifierImpl notifier;

    private QuoteRequest request;
    private User buyer;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(notifier, "frontendBaseUrl", "https://ethiobuildconnect.et");
        Organization seller = Organization.builder().name("Abay Cement").build();
        seller.setId(UUID.randomUUID());
        seller.setContact(
                OrganizationContact.builder()
                        .organization(seller)
                        .email("sales@abay.example")
                        .build());
        MarketListing listing = new MarketListing();
        listing.setTitle("OPC cement 50 kg");
        buyer = new User();
        buyer.setId(UUID.randomUUID());
        buyer.setFirstName("Sara");
        buyer.setEmail("sara@example.com");
        request = new QuoteRequest();
        request.setId(UUID.randomUUID());
        request.setListing(listing);
        request.setSeller(seller);
        request.setBuyerUserId(buyer.getId());
    }

    @Test
    void aQuoteRequestEmailsTheSellerAndTheRequester() {
        when(mailer.configured()).thenReturn(true);
        when(users.findByOrganizationId(any())).thenReturn(List.of());
        when(users.findById(buyer.getId())).thenReturn(Optional.of(buyer));

        notifier.quoteRequested(request);

        ArgumentCaptor<BrandedMail> sent = ArgumentCaptor.forClass(BrandedMail.class);
        verify(mailer, times(2)).sendLater(sent.capture());
        assertThat(sent.getAllValues().get(0).getTo()).containsExactly("sales@abay.example");
        assertThat(sent.getAllValues().get(1).getTo()).containsExactly("sara@example.com");
        assertThat(sent.getAllValues().get(1).getSubject()).startsWith("Quote request sent");
    }

    @Test
    void aDeclinedQuoteRequestIsEmailedToTheRequester() {
        when(mailer.configured()).thenReturn(true);
        when(users.findById(buyer.getId())).thenReturn(Optional.of(buyer));

        notifier.quoteDeclined(request);

        ArgumentCaptor<BrandedMail> sent = ArgumentCaptor.forClass(BrandedMail.class);
        verify(mailer).sendLater(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly("sara@example.com");
    }

    @Test
    void anAccountWithoutEmailGetsNoMailAndNothingFails() {
        buyer.setEmail(null);
        when(users.findById(buyer.getId())).thenReturn(Optional.of(buyer));

        notifier.quoteDeclined(request);

        verify(mailer, never()).sendLater(any());
    }

    @Test
    void acceptingAQuoteEmailsTheSellerAndConfirmsTheOrderToTheBuyer() {
        when(mailer.configured()).thenReturn(true);
        when(users.findByOrganizationId(any())).thenReturn(List.of());
        when(users.findById(buyer.getId())).thenReturn(Optional.of(buyer));
        com.housingplatform.market.domain.ProductOrder order =
                new com.housingplatform.market.domain.ProductOrder();
        order.setId(UUID.randomUUID());
        order.setOrderNumber("PO-2026-0101");

        notifier.quoteAccepted(request, order);

        ArgumentCaptor<BrandedMail> sent = ArgumentCaptor.forClass(BrandedMail.class);
        verify(mailer, times(2)).sendLater(sent.capture());
        assertThat(sent.getAllValues().get(0).getTo()).containsExactly("sales@abay.example");
        assertThat(sent.getAllValues().get(1).getTo()).containsExactly("sara@example.com");
        assertThat(sent.getAllValues().get(1).getSubject()).startsWith("Order PO-2026-0101 placed");
    }
}
