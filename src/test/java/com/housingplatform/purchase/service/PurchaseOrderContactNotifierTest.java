package com.housingplatform.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.service.impl.PurchaseOrderContactNotifierImpl;
import com.housingplatform.shared.mail.BrandedMail;
import com.housingplatform.shared.mail.BrandedMailSender;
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

/** The buyer of a property hears about the purchase order by email, not only in the app. */
@ExtendWith(MockitoExtension.class)
class PurchaseOrderContactNotifierTest {

    @Mock private BrandedMailSender mailer;
    @Mock private UserRepository users;
    @InjectMocks private PurchaseOrderContactNotifierImpl notifier;

    private PropertyPurchaseOrder order;
    private User buyer;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(notifier, "frontendBaseUrl", "https://ethiobuildconnect.et/");
        buyer = new User();
        buyer.setId(UUID.randomUUID());
        buyer.setFirstName("Sara");
        buyer.setEmail("sara@example.com");
        order = new PropertyPurchaseOrder();
        order.setId(UUID.randomUUID());
        order.setOrderNumber("PPO-2026-003");
        order.setBuyerId(buyer.getId());
        order.setContactPhone("+251911000000");
    }

    @Test
    void theBuyerIsEmailedAtTheOrdersContactEmail() {
        order.setContactEmail("sara.work@example.com");
        when(users.findById(buyer.getId())).thenReturn(Optional.of(buyer));
        when(mailer.configured()).thenReturn(true);

        notifier.notifyBuyer(order, "Purchase order PPO-2026-003 received", "We sent it.");

        ArgumentCaptor<BrandedMail> sent = ArgumentCaptor.forClass(BrandedMail.class);
        verify(mailer).sendLater(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly("sara.work@example.com");
        assertThat(sent.getValue().getSubject()).startsWith("Purchase order PPO-2026-003 received");
    }

    @Test
    void withoutAContactEmailTheBuyerAccountsEmailIsUsed() {
        when(users.findById(buyer.getId())).thenReturn(Optional.of(buyer));
        when(mailer.configured()).thenReturn(true);

        notifier.notifyBuyer(order, "Purchase order PPO-2026-003 received", "We sent it.");

        ArgumentCaptor<BrandedMail> sent = ArgumentCaptor.forClass(BrandedMail.class);
        verify(mailer).sendLater(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly("sara@example.com");
    }

    @Test
    void noEmailAnywhereSendsNothing() {
        buyer.setEmail(null);
        when(users.findById(buyer.getId())).thenReturn(Optional.of(buyer));

        notifier.notifyBuyer(order, "t", "b");

        verify(mailer, never()).sendLater(any());
    }
}
