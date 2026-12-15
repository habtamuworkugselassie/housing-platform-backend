package com.housingplatform.purchase.service.impl;

import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.RealEstateAgentRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.notification.domain.Notification;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder.PurchaseOrderStatus;
import com.housingplatform.purchase.dto.PurchaseOrderEvents.PurchaseAgreementIssuedEvent;
import com.housingplatform.purchase.dto.PurchaseOrderEvents.PurchaseDepositPaidEvent;
import com.housingplatform.purchase.dto.PurchaseOrderEvents.PurchaseOrderCreatedEvent;
import com.housingplatform.purchase.dto.PurchaseOrderEvents.PurchaseOrderStatusChangedEvent;
import com.housingplatform.purchase.repository.PropertyPurchaseOrderRepository;
import com.housingplatform.purchase.service.PurchaseOrderContactNotifier;
import com.housingplatform.purchase.service.PurchaseOrderNotificationListener;
import com.housingplatform.shared.mail.BrandedMail;
import com.housingplatform.shared.mail.BrandedMailSender;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** See {@link PurchaseOrderNotificationListener}. */
@Component
@RequiredArgsConstructor
@Slf4j
public class PurchaseOrderNotificationListenerImpl implements PurchaseOrderNotificationListener {

    private final PropertyPurchaseOrderRepository orderRepository;
    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final RealEstateAgentRepository agentRepository;
    private final PurchaseOrderContactNotifier contactNotifier;
    private final OrganizationRepository organizationRepository;
    private final BrandedMailSender mailer;

    @Value("${app.frontend-base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Override
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onCreated(PurchaseOrderCreatedEvent event) {
        orderRepository
                .findById(event.purchaseOrderId())
                .ifPresent(
                        order -> {
                            String title = "New purchase order " + order.getOrderNumber();
                            String body =
                                    order.isFinanced()
                                            ? "A buyer placed a bank-financed purchase order on your listing."
                                            : "A buyer placed a cash purchase order on your listing.";
                            notifySeller(order, title, body);
                            if (order.isFinanced()) {
                                notify(
                                        bankUsers(order),
                                        "Loan application via purchase order "
                                                + order.getOrderNumber(),
                                        "A buyer applied for financing through a property purchase order.",
                                        order);
                            }
                            contactNotifier.notifyBuyer(
                                    order,
                                    "Purchase order " + order.getOrderNumber() + " received",
                                    "We have sent your order to the seller. You will be notified when they respond.");
                        });
    }

    /** Who cancelled, why, and what happens to the deposit: both sides read the same notice. */
    public static String cancellationNotice(PropertyPurchaseOrder order) {
        StringBuilder b = new StringBuilder();
        b.append(
                switch (order.getCancelledBy()) {
                    case BUYER -> "The buyer cancelled this order.";
                    case SELLER -> "The seller withdrew from this sale.";
                    default -> "This order was cancelled by the platform.";
                });
        if (order.getCancellationReason() != null && !order.getCancellationReason().isBlank()) {
            b.append(" Reason: ").append(order.getCancellationReason().trim()).append('.');
        }
        var d = order.getDeposit();
        if (d != null && d.getRefundAmount() != null) {
            String currency = d.getCurrency().getCode();
            if (d.getRetainedAmount() != null && d.getRetainedAmount().signum() > 0) {
                b.append(" Of the ")
                        .append(d.getAmount().toPlainString())
                        .append(' ')
                        .append(currency)
                        .append(" deposit, ")
                        .append(d.getRefundAmount().toPlainString())
                        .append(' ')
                        .append(currency)
                        .append(" is refunded under the order's cancellation terms.");
            } else {
                b.append(" The deposit of ")
                        .append(d.getAmount().toPlainString())
                        .append(' ')
                        .append(currency)
                        .append(" is refunded in full.");
            }
        }
        return b.toString();
    }

    @Override
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onStatusChanged(PurchaseOrderStatusChangedEvent event) {
        orderRepository
                .findById(event.purchaseOrderId())
                .ifPresent(
                        order -> {
                            String title =
                                    "Purchase order "
                                            + order.getOrderNumber()
                                            + " is now "
                                            + describe(event.toStatus());
                            String body =
                                    event.toStatus() == PurchaseOrderStatus.CANCELLED
                                                    && order.getCancelledBy() != null
                                            ? cancellationNotice(order)
                                            : "Status changed from "
                                                    + event.fromStatus()
                                                    + " to "
                                                    + event.toStatus()
                                                    + ".";
                            notify(Set.of(order.getBuyerId()), title, body, order);
                            contactNotifier.notifyBuyer(order, title, body);
                            if (event.toStatus() == PurchaseOrderStatus.CANCELLED
                                    || event.toStatus() == PurchaseOrderStatus.AWAITING_PAYMENT
                                    || event.toStatus() == PurchaseOrderStatus.AWAITING_FINANCING) {
                                notifySeller(order, title, body);
                            }
                            if (order.getFinancing() != null
                                    && (event.toStatus() == PurchaseOrderStatus.CANCELLED
                                            || event.toStatus() == PurchaseOrderStatus.REJECTED
                                            || event.toStatus() == PurchaseOrderStatus.EXPIRED)) {
                                notify(bankUsers(order), title, body, order);
                            }
                        });
    }

    @Override
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onAgreementIssued(PurchaseAgreementIssuedEvent event) {
        orderRepository
                .findById(event.purchaseOrderId())
                .ifPresent(
                        order ->
                                order.getAgreements().stream()
                                        .filter(a -> a.getId().equals(event.agreementId()))
                                        .findFirst()
                                        .ifPresent(
                                                agreement -> {
                                                    String title =
                                                            "Agreement to sign: "
                                                                    + agreement.getTitle()
                                                                    + " ("
                                                                    + order.getOrderNumber()
                                                                    + ")";
                                                    String body =
                                                            "A new agreement with "
                                                                    + agreement.getProviderName()
                                                                    + " awaits your signature.";
                                                    notify(
                                                            Set.of(order.getBuyerId()),
                                                            title,
                                                            body,
                                                            order);
                                                    contactNotifier.notifyBuyer(order, title, body);
                                                }));
    }

    @Override
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onDepositPaid(PurchaseDepositPaidEvent event) {
        orderRepository
                .findById(event.purchaseOrderId())
                .ifPresent(
                        order -> {
                            String title =
                                    "Reservation deposit received for " + order.getOrderNumber();
                            String thanks = "Thank you, your reservation deposit was received.";
                            notify(Set.of(order.getBuyerId()), title, thanks, order);
                            contactNotifier.notifyBuyer(order, title, thanks);
                            notifySeller(
                                    order, title, "The buyer's reservation deposit has been paid.");
                        });
    }

    /**
     * The seller hears in the app and by email: the listing's agent, the company's contact email
     * and its users. Banks are told in the app only.
     */
    private void notifySeller(PropertyPurchaseOrder order, String title, String body) {
        notify(sellerUsers(order), title, body, order);
        Set<String> to = new LinkedHashSet<>();
        if (order.getAgentId() != null) {
            agentRepository
                    .findById(order.getAgentId())
                    .map(a -> a.getUser())
                    .map(User::getEmail)
                    .ifPresent(to::add);
        }
        if (order.getRealEstateCompanyId() != null) {
            organizationRepository
                    .findById(order.getRealEstateCompanyId())
                    .map(o -> o.getContact() == null ? null : o.getContact().getEmail())
                    .ifPresent(to::add);
            userRepository.findByOrganizationId(order.getRealEstateCompanyId()).stream()
                    .map(User::getEmail)
                    .forEach(to::add);
        }
        to.removeIf(e -> e == null || e.isBlank());
        if (to.isEmpty() || !mailer.configured()) return;
        try {
            BrandedMail m =
                    BrandedMail.create()
                            .subject(title + " - Ethio Build Connect")
                            .title(title)
                            .greeting("Hello,")
                            .paragraph(body)
                            .cta(
                                    "Open the order",
                                    frontendBaseUrl.replaceAll("/$", "")
                                            + "/seller/purchase-orders/"
                                            + order.getId())
                            .closing("Ethio Build Connect");
            to.forEach(m::to);
            mailer.sendLater(m);
        } catch (RuntimeException e) {
            log.warn(
                    "Could not email the seller of purchase order {}: {}",
                    order.getOrderNumber(),
                    e.getMessage());
        }
    }

    private Set<UUID> sellerUsers(PropertyPurchaseOrder order) {
        Set<UUID> users = new LinkedHashSet<>();
        if (order.getAgentId() != null) {
            agentRepository
                    .findById(order.getAgentId())
                    .map(a -> a.getUser())
                    .map(User::getId)
                    .ifPresent(users::add);
        }
        if (order.getRealEstateCompanyId() != null) {
            userRepository.findByOrganizationId(order.getRealEstateCompanyId()).stream()
                    .map(User::getId)
                    .forEach(users::add);
        }
        return users;
    }

    private Set<UUID> bankUsers(PropertyPurchaseOrder order) {
        Set<UUID> users = new LinkedHashSet<>();
        if (order.getFinancing() != null) {
            userRepository.findByOrganizationId(order.getFinancing().getBankId()).stream()
                    .map(User::getId)
                    .forEach(users::add);
        }
        return users;
    }

    private void notify(
            Set<UUID> userIds, String title, String message, PropertyPurchaseOrder order) {
        for (UUID userId : userIds) {
            try {
                notificationRepository.save(
                        Notification.builder()
                                .userId(userId)
                                .title(title)
                                .message(message)
                                .type(Notification.NotificationType.PURCHASE_ORDER_UPDATE)
                                .status(Notification.NotificationStatus.SENT)
                                .actionUrl("/purchase-orders/" + order.getId())
                                .build());
            } catch (RuntimeException e) {
                log.warn(
                        "Could not notify user {} about purchase order {}",
                        userId,
                        order.getOrderNumber(),
                        e);
            }
        }
    }

    private static String describe(PurchaseOrderStatus status) {
        return status.name().toLowerCase().replace('_', ' ');
    }
}
