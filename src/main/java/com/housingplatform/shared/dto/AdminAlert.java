package com.housingplatform.shared.dto;

import com.housingplatform.shared.domain.BaseEntity;
import com.housingplatform.shared.security.UserContext;
import java.util.UUID;
import org.hibernate.Hibernate;

/**
 * Something happened that an admin has to look at: a company registered, an enquiry arrived, a
 * document was uploaded, content was reported. A service publishes it with {@code
 * ApplicationEventPublisher}; the notification module writes one notification for every admin after
 * the change is committed ({@code AdminAlertListener}). The service knows nothing about who the
 * admins are or how they are told.
 *
 * @param title what happened, in a few words
 * @param message the detail an admin needs to recognise it
 * @param actionPath the admin portal page where it is dealt with, e.g. {@code /admin/reports}
 * @param targetType the kind of record it is about: the entity's own name ({@code ContentReport})
 * @param targetId that record. An admin is told once about one record, however often it is
 *     published
 * @param actorUserId who did it, when signed in: that account is not notified of its own action
 */
public record AdminAlert(
        String title,
        String message,
        String actionPath,
        String targetType,
        UUID targetId,
        UUID actorUserId) {

    /**
     * An alert about a saved record, with whoever is signed in on this request as the one who did
     * it.
     */
    public static AdminAlert about(
            BaseEntity target, String title, String message, String actionPath) {
        return new AdminAlert(
                title,
                message,
                actionPath,
                Hibernate.getClass(target).getSimpleName(),
                target.getId(),
                UserContext.getCurrentUserIdOrNull());
    }
}
