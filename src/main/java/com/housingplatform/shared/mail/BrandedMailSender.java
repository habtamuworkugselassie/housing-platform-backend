package com.housingplatform.shared.mail;

/** Sends a {@link BrandedMail}; false when mail is not configured or sending failed (logged). */
public interface BrandedMailSender {

    boolean configured();

    boolean send(BrandedMail mail);

    /**
     * Sends on a background thread. The mail must be fully built before the call: unlike handing an
     * entity to an {@code @Async} method, nothing here touches the caller's JPA session.
     */
    default void sendLater(BrandedMail mail) {
        send(mail);
    }
}
