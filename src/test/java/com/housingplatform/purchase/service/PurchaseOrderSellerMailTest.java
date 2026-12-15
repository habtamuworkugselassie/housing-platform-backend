package com.housingplatform.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationContact;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.RealEstateAgentRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder.PurchaseOrderStatus;
import com.housingplatform.purchase.dto.PurchaseOrderEvents.PurchaseOrderCreatedEvent;
import com.housingplatform.purchase.dto.PurchaseOrderEvents.PurchaseOrderStatusChangedEvent;
import com.housingplatform.purchase.repository.PropertyPurchaseOrderRepository;
import com.housingplatform.purchase.service.impl.PurchaseOrderNotificationListenerImpl;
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

/** The seller company is emailed about a new property purchase order and every change to it. */
@ExtendWith(MockitoExtension.class)
class PurchaseOrderSellerMailTest {

    @Mock private PropertyPurchaseOrderRepository orders;
    @Mock private NotificationRepository notifications;
    @Mock private UserRepository users;
    @Mock private RealEstateAgentRepository agents;
    @Mock private PurchaseOrderContactNotifier contactNotifier;
    @Mock private OrganizationRepository organizations;
    @Mock private BrandedMailSender mailer;
    @InjectMocks private PurchaseOrderNotificationListenerImpl listener;

    private PropertyPurchaseOrder order;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(listener, "frontendBaseUrl", "https://ethiobuildconnect.et");
        Organization company = Organization.builder().name("Merit Properties").build();
        company.setId(UUID.randomUUID());
        company.setContact(
                OrganizationContact.builder()
                        .organization(company)
                        .email("sales@merit.example")
                        .build());
        User member = new User();
        member.setId(UUID.randomUUID());
        member.setEmail("agent@merit.example");
        order = new PropertyPurchaseOrder();
        order.setId(UUID.randomUUID());
        order.setOrderNumber("PPO-2026-003");
        order.setBuyerId(UUID.randomUUID());
        order.setRealEstateCompanyId(company.getId());
        when(orders.findById(order.getId())).thenReturn(Optional.of(order));
        when(organizations.findById(company.getId())).thenReturn(Optional.of(company));
        when(users.findByOrganizationId(company.getId())).thenReturn(List.of(member));
        when(mailer.configured()).thenReturn(true);
    }

    @Test
    void aNewOrderEmailsTheSellerAndTheBuyer() {
        listener.onCreated(new PurchaseOrderCreatedEvent(order.getId()));

        ArgumentCaptor<BrandedMail> sent = ArgumentCaptor.forClass(BrandedMail.class);
        verify(mailer).sendLater(sent.capture());
        assertThat(sent.getValue().getTo())
                .containsExactlyInAnyOrder("sales@merit.example", "agent@merit.example");
        assertThat(sent.getValue().getSubject()).startsWith("New purchase order PPO-2026-003");
        verify(contactNotifier).notifyBuyer(eq(order), anyString(), anyString());
    }

    @Test
    void everyStatusChangeEmailsTheSellerInPlainWords() {
        listener.onStatusChanged(
                new PurchaseOrderStatusChangedEvent(
                        order.getId(),
                        PurchaseOrderStatus.AWAITING_FINANCING,
                        PurchaseOrderStatus.FINANCING_APPROVED));

        ArgumentCaptor<BrandedMail> sent = ArgumentCaptor.forClass(BrandedMail.class);
        verify(mailer).sendLater(sent.capture());
        assertThat(sent.getValue().getSubject()).contains("is now financing approved");
        verify(contactNotifier).notifyBuyer(eq(order), anyString(), any());
    }
}
