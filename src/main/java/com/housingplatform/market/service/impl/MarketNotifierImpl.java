package com.housingplatform.market.service.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.QuoteRequest;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.domain.TenderBid;
import com.housingplatform.market.service.MarketNotifier;
import com.housingplatform.notification.domain.Notification;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.shared.mail.BrandedMail;
import com.housingplatform.shared.mail.BrandedMailSender;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** See {@link MarketNotifier}. */
@Component
@RequiredArgsConstructor
@Slf4j
public class MarketNotifierImpl implements MarketNotifier {

    private final NotificationRepository notifications;
    private final UserRepository users;
    private final BrandedMailSender mailer;

    /**
     * How the bid-opening date reads in a message: 20 December 2026 at 10:00 (Addis Ababa time).
     */
    private static final java.time.format.DateTimeFormatter OPENING =
            java.time.format.DateTimeFormatter.ofPattern(
                    "d MMMM yyyy 'at' HH:mm '(Addis Ababa time)'", java.util.Locale.ENGLISH);

    @Value("${app.frontend-base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    // ------------------------------------------------------------------ quotes

    @Override
    public void quoteRequested(QuoteRequest r) {
        String title = "New quote request: " + r.getListing().getTitle();
        String body =
                "A buyer asked for a quote on \""
                        + r.getListing().getTitle()
                        + "\""
                        + (r.getQuantity() != null
                                ? " (" + plain(r.getQuantity()) + " " + nz(r.getUnit()) + ")"
                                : "")
                        + ". Reply from your seller console.";
        notifyOrganization(r.getSeller(), title, body, "/workspace/marketplace/quotes");
        mailOrganization(
                r.getSeller(), title, body, "Open the request", "/workspace/marketplace/quotes");
        // The requester gets a receipt too, as an enquiry does.
        String bTitle = "Quote request sent: " + r.getListing().getTitle();
        String bBody =
                "Your request for a price on \""
                        + r.getListing().getTitle()
                        + "\" was sent to "
                        + r.getSeller().getName()
                        + ". You will hear from us when they reply.";
        notifyUser(
                r.getBuyerUserId(), bTitle, bBody, "/workspace/marketplace/my-quotes/" + r.getId());
        mailUser(
                r.getBuyerUserId(),
                bTitle,
                bBody,
                "View the request",
                "/workspace/marketplace/my-quotes/" + r.getId());
    }

    @Override
    public void quoteSent(QuoteRequest r) {
        String title = "You received a quote for " + r.getListing().getTitle();
        String body =
                r.getSeller().getName()
                        + " sent you a price for \""
                        + r.getListing().getTitle()
                        + "\". Review it and place an order before it expires.";
        notifyUser(
                r.getBuyerUserId(), title, body, "/workspace/marketplace/my-quotes/" + r.getId());
        mailUser(
                r.getBuyerUserId(),
                title,
                body,
                "View the quote",
                "/workspace/marketplace/my-quotes/" + r.getId());
    }

    @Override
    public void quoteDeclined(QuoteRequest r) {
        String title = "Quote request declined: " + r.getListing().getTitle();
        String body =
                r.getSeller().getName()
                        + " could not quote this request"
                        + (r.getDeclineReason() != null ? ": " + r.getDeclineReason() : ".");
        notifyUser(
                r.getBuyerUserId(), title, body, "/workspace/marketplace/my-quotes/" + r.getId());
        mailUser(
                r.getBuyerUserId(),
                title,
                body,
                "View the request",
                "/workspace/marketplace/my-quotes/" + r.getId());
    }

    @Override
    public void quoteAccepted(QuoteRequest r, ProductOrder order) {
        String title = "Quote accepted - order " + order.getOrderNumber();
        String body =
                "The buyer accepted your quote for \""
                        + r.getListing().getTitle()
                        + "\". Order "
                        + order.getOrderNumber()
                        + " is waiting for your confirmation.";
        notifyOrganization(
                r.getSeller(), title, body, "/workspace/marketplace/orders/" + order.getId());
        mailOrganization(
                r.getSeller(),
                title,
                body,
                "Open the order",
                "/workspace/marketplace/orders/" + order.getId());
        // Accepting a quote places an order: the buyer gets the same confirmation as any order.
        String bTitle = "Order " + order.getOrderNumber() + " placed";
        String bBody =
                "You accepted the quote from "
                        + r.getSeller().getName()
                        + " for \""
                        + r.getListing().getTitle()
                        + "\". Order "
                        + order.getOrderNumber()
                        + " was sent to them; you will be notified when they confirm it.";
        notifyUser(
                r.getBuyerUserId(),
                bTitle,
                bBody,
                "/workspace/marketplace/my-orders/" + order.getId());
        mailUser(
                r.getBuyerUserId(),
                bTitle,
                bBody,
                "Track the order",
                "/workspace/marketplace/my-orders/" + order.getId());
    }

    // ------------------------------------------------------------------ orders

    @Override
    public void orderPlaced(ProductOrder o) {
        String title = "New order " + o.getOrderNumber();
        String body =
                "You received order "
                        + o.getOrderNumber()
                        + " for "
                        + firstItem(o)
                        + " ("
                        + o.getCurrency()
                        + " "
                        + plain(o.getSubtotal())
                        + "). Accept or decline it in your seller console.";
        notifyOrganization(
                o.getSeller(), title, body, "/workspace/marketplace/orders/" + o.getId());
        mailOrganization(
                o.getSeller(),
                title,
                body,
                "Review the order",
                "/workspace/marketplace/orders/" + o.getId());
        String bTitle = "Order " + o.getOrderNumber() + " placed";
        String bBody =
                "Your order for "
                        + firstItem(o)
                        + " was sent to "
                        + o.getSeller().getName()
                        + ". You will be notified when the seller confirms it.";
        notifyUser(
                o.getBuyerUserId(), bTitle, bBody, "/workspace/marketplace/my-orders/" + o.getId());
        mailUser(
                o.getBuyerUserId(),
                bTitle,
                bBody,
                "Track the order",
                "/workspace/marketplace/my-orders/" + o.getId());
    }

    @Override
    public void orderStatusChanged(ProductOrder o, String note) {
        String what =
                switch (o.getStatus()) {
                    case ACCEPTED -> o.getPaymentMethod() == ProductOrder.PaymentMethod.ON_DELIVERY
                            ? "accepted your order. Payment is due on delivery."
                            : "accepted your order. Please complete the payment to proceed.";
                    case PAID -> "confirmed your payment.";
                    case DISPATCHED -> "dispatched your order.";
                    case DELIVERED -> "marked the order as delivered.";
                    case COMPLETED -> "completed the order. Thank you for buying on Ethio Build Connect.";
                    case REJECTED -> "declined your order" + (note != null ? ": " + note : ".");
                    case CANCELLED -> "The order was cancelled"
                            + (note != null ? ": " + note : ".");
                    default -> "updated your order.";
                };
        String title = "Order " + o.getOrderNumber() + ": " + describe(o.getStatus());
        String body =
                (o.getStatus() == ProductOrder.Status.CANCELLED
                                ? ""
                                : o.getSeller().getName() + " ")
                        + what;
        notifyUser(
                o.getBuyerUserId(), title, body, "/workspace/marketplace/my-orders/" + o.getId());
        mailUser(
                o.getBuyerUserId(),
                title,
                body,
                "View the order",
                "/workspace/marketplace/my-orders/" + o.getId());
    }

    @Override
    public void buyerUpdatedOrder(ProductOrder o, String what) {
        String title = "Order " + o.getOrderNumber() + ": " + what;
        String body = "Order " + o.getOrderNumber() + " for " + firstItem(o) + ": " + what + ".";
        notifyOrganization(
                o.getSeller(), title, body, "/workspace/marketplace/orders/" + o.getId());
        mailOrganization(
                o.getSeller(),
                title,
                body,
                "Open the order",
                "/workspace/marketplace/orders/" + o.getId());
    }

    // ------------------------------------------------------------------ tenders

    @Override
    public void tenderInvitation(Tender t, Organization org) {
        String title = "Tender invitation: " + t.getTitle();
        String body =
                t.getDeveloper().getName()
                        + " invites you to bid on \""
                        + t.getTitle()
                        + "\" ("
                        + t.getReference()
                        + ")"
                        + (t.getSubmissionDeadline() != null
                                ? ". Submission deadline: "
                                        + t.getSubmissionDeadline().toLocalDate()
                                : "")
                        + ". Open the tender to read the scope and submit your bid.";
        notifyOrganization(org, title, body, "/workspace/bids/" + t.getId());
        if (!t.isSample())
            mailOrganization(org, title, body, "View the tender", "/workspace/bids/" + t.getId());
    }

    @Override
    public void tenderReopened(Tender t, Organization org) {
        String title = "Tender reopened for bids: " + t.getReference();
        String body =
                t.getDeveloper().getName()
                        + " has reopened \""
                        + t.getTitle()
                        + "\" for bids. The new submission deadline is "
                        + com.housingplatform.shared.util.PlatformTime.inAddis(
                                        t.getSubmissionDeadline())
                                .format(OPENING)
                        + ".";
        notifyOrganization(org, title, body, "/workspace/bids/" + t.getId());
        if (!t.isSample())
            mailOrganization(org, title, body, "Submit your bid", "/workspace/bids/" + t.getId());
    }

    @Override
    public void tenderReminder(Tender t, Organization org) {
        String title = "Tender closing soon: " + t.getReference();
        String body =
                "\""
                        + t.getTitle()
                        + "\" closes for bids on "
                        + t.getSubmissionDeadline()
                        + ". You have not submitted a bid yet.";
        notifyOrganization(org, title, body, "/workspace/bids/" + t.getId());
        if (!t.isSample())
            mailOrganization(org, title, body, "Submit your bid", "/workspace/bids/" + t.getId());
    }

    /**
     * Tells the company that posted the tender that a bid came in, in the app and by email, as a
     * seller hears about a new order or quote request. Bids are sealed until the opening date, so
     * the message names the bidder and never the amount.
     */
    @Override
    public void bidReceived(Tender t, Organization bidder) {
        String title = "New bid on " + t.getReference();
        String body =
                bidder.getName()
                        + " submitted a bid on \""
                        + t.getTitle()
                        + "\". Amounts open on "
                        + (t.getOpeningAt() != null
                                ? com.housingplatform.shared.util.PlatformTime.inAddis(
                                                t.getOpeningAt())
                                        .format(OPENING)
                                : "the submission deadline")
                        + ".";
        String path = "/workspace/my-tenders/" + t.getId();
        notifyOrganization(t.getDeveloper(), title, body, path);
        if (!t.isSample()) mailOrganization(t.getDeveloper(), title, body, "View the tender", path);
    }

    @Override
    public void tenderOpened(Tender t, long bids) {
        String title = "Tender opened: " + t.getReference();
        String body =
                "\""
                        + t.getTitle()
                        + "\" is open for evaluation with "
                        + bids
                        + " bid"
                        + (bids == 1 ? "" : "s")
                        + ". Compare, score and award from your console.";
        notifyOrganization(t.getDeveloper(), title, body, "/workspace/my-tenders/" + t.getId());
        if (!t.isSample())
            mailOrganization(
                    t.getDeveloper(),
                    title,
                    body,
                    "Evaluate the bids",
                    "/workspace/my-tenders/" + t.getId());
    }

    @Override
    public void questionAnswered(Tender t, Organization org) {
        String title = "Question answered on " + t.getReference();
        String body =
                t.getDeveloper().getName()
                        + " answered a clarification question on \""
                        + t.getTitle()
                        + "\".";
        notifyOrganization(org, title, body, "/workspace/bids/" + t.getId());
    }

    @Override
    public void bidOutcome(Tender t, Organization bidder, TenderBid.Status status, String message) {
        String what =
                switch (status) {
                    case SHORTLISTED -> "Your bid was shortlisted.";
                    case AWARDED -> "Congratulations: your bid was awarded the contract.";
                    case REJECTED -> "Your bid was not selected"
                            + (message != null && !message.isBlank() ? ": " + message : ".");
                    default -> "Your bid was updated.";
                };
        String title = "Tender " + t.getReference() + ": " + status.name().toLowerCase();
        String body = "\"" + t.getTitle() + "\" by " + t.getDeveloper().getName() + ". " + what;
        notifyOrganization(bidder, title, body, "/workspace/bids/" + t.getId());
        if (!t.isSample())
            mailOrganization(
                    bidder, title, body, "View the tender", "/workspace/bids/" + t.getId());
    }

    // ------------------------------------------------------------------ helpers

    private void notifyOrganization(Organization org, String title, String body, String path) {
        for (UUID id : memberIds(org)) notifyUser(id, title, body, path);
    }

    private void notifyUser(UUID userId, String title, String body, String path) {
        if (userId == null) return;
        try {
            notifications.save(
                    Notification.builder()
                            .userId(userId)
                            .title(title)
                            .message(body)
                            .type(Notification.NotificationType.PURCHASE_ORDER_UPDATE)
                            .status(Notification.NotificationStatus.SENT)
                            .actionUrl(path)
                            .build());
        } catch (RuntimeException e) {
            log.warn("Could not notify user {}: {}", userId, e.getMessage());
        }
    }

    private void mailOrganization(
            Organization org, String title, String body, String cta, String path) {
        Set<String> addresses = new LinkedHashSet<>();
        if (org.getContact() != null && org.getContact().getEmail() != null)
            addresses.add(org.getContact().getEmail());
        for (User u : users.findByOrganizationId(org.getId()))
            if (u.getEmail() != null) addresses.add(u.getEmail());
        send(addresses, null, title, body, cta, path);
    }

    private void mailUser(UUID userId, String title, String body, String cta, String path) {
        if (userId == null) return;
        // An account without an email gets the in-app notice only (Set.of(null) would throw and
        // fail the order or quote).
        users.findById(userId)
                .filter(u -> u.getEmail() != null && !u.getEmail().isBlank())
                .ifPresent(
                        u -> send(Set.of(u.getEmail()), u.getFirstName(), title, body, cta, path));
    }

    private void send(
            Set<String> to, String firstName, String title, String body, String cta, String path) {
        if (to.isEmpty() || !mailer.configured()) return;
        try {
            BrandedMail m =
                    BrandedMail.create()
                            .subject(title + " - Ethio Build Connect")
                            .title(title)
                            .greeting(
                                    firstName != null && !firstName.isBlank()
                                            ? "Hello " + firstName + ","
                                            : "Hello,")
                            .paragraph(body)
                            .cta(cta, base() + path)
                            .closing("Ethio Build Connect marketplace");
            to.forEach(m::to);
            mailer.sendLater(m);
        } catch (RuntimeException e) {
            log.warn("Could not send marketplace mail '{}': {}", title, e.getMessage());
        }
    }

    private Set<UUID> memberIds(Organization org) {
        Set<UUID> ids = new LinkedHashSet<>();
        if (org.getPrimaryContact() != null) ids.add(org.getPrimaryContact().getId());
        List<User> members = users.findByOrganizationId(org.getId());
        members.forEach(u -> ids.add(u.getId()));
        return ids;
    }

    private String base() {
        return frontendBaseUrl == null ? "" : frontendBaseUrl.replaceAll("/$", "");
    }

    private static String firstItem(ProductOrder o) {
        if (o.getItems().isEmpty()) return "your items";
        var i = o.getItems().get(0);
        return plain(i.getQuantity()) + " " + nz(i.getUnit()) + " " + i.getTitle();
    }

    private static String plain(java.math.BigDecimal v) {
        return v == null ? "" : v.stripTrailingZeros().toPlainString();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    static String describe(ProductOrder.Status s) {
        return s.name().toLowerCase().replace('_', ' ');
    }
}
