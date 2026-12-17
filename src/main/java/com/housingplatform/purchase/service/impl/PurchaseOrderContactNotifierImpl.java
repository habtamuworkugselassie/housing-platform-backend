package com.housingplatform.purchase.service.impl;

import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.service.PurchaseOrderContactNotifier;
import com.housingplatform.shared.mail.BrandedMail;
import com.housingplatform.shared.mail.BrandedMailSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Emails the buyer at the order's contact email, or the buyer account's email when the order has
 * none. SMS has no gateway yet, so the text for the contact phone is only logged.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PurchaseOrderContactNotifierImpl implements PurchaseOrderContactNotifier {

    private final BrandedMailSender mailer;
    private final UserRepository users;

    @Value("${app.frontend-base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Override
    public void notifyBuyer(PropertyPurchaseOrder order, String subject, String message) {
        log.info(
                "[purchase-order {}] SMS to {} (no gateway, not sent): {}",
                order.getOrderNumber(),
                order.getContactPhone(),
                subject);
        String to = blankToNull(order.getContactEmail());
        String firstName = null;
        if (order.getBuyerId() != null) {
            var buyer = users.findById(order.getBuyerId()).orElse(null);
            if (buyer != null) {
                if (to == null) to = blankToNull(buyer.getEmail());
                firstName = buyer.getFirstName();
            }
        }
        if (to == null) {
            log.info("[purchase-order {}] no buyer email; not emailed", order.getOrderNumber());
            return;
        }
        if (!mailer.configured()) {
            log.warn("Mail not configured. Purchase order {} not emailed", order.getOrderNumber());
            return;
        }
        try {
            mailer.sendLater(
                    BrandedMail.create()
                            .to(to)
                            .subject(subject + " - Ethio Build Connect")
                            .title(subject)
                            .greeting(
                                    firstName != null && !firstName.isBlank()
                                            ? "Hello " + firstName + ","
                                            : "Hello,")
                            .paragraph(message)
                            .cta(
                                    "View your order",
                                    base() + "/workspace/purchases/" + order.getId())
                            .closing("Ethio Build Connect"));
        } catch (RuntimeException e) {
            log.warn(
                    "Could not email purchase order {} to the buyer: {}",
                    order.getOrderNumber(),
                    e.getMessage());
        }
    }

    private String base() {
        return frontendBaseUrl == null ? "" : frontendBaseUrl.replaceAll("/$", "");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
