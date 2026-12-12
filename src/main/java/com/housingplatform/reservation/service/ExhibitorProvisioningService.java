package com.housingplatform.reservation.service;

import com.housingplatform.reservation.dto.ReservationDtos.AdminRow;
import com.housingplatform.reservation.dto.ReservationPaidEvent;
import java.util.UUID;

/**
 * Turns a paid reservation into an exhibitor account: the organization (found by the contact's
 * existing account or email, or created), its primary user, an approved sponsorship for the
 * reserved package, and an invitation email with a set-password link. Idempotent: a reservation
 * already linked to an organization is left alone unless a re-invite is asked for.
 */
public interface ExhibitorProvisioningService {

    void onPaid(ReservationPaidEvent event);

    /**
     * @param resendInvite when the reservation is already linked, send the invitation again (or a
     *     "your portal is ready" note when the user already has a password).
     */
    AdminRow provision(UUID reservationId, boolean resendInvite);

    static String[] splitName(String full) {
        String n = full == null ? "" : full.trim().replaceAll("\\s+", " ");
        int i = n.indexOf(' ');
        if (n.isEmpty()) return new String[] {"Exhibitor", "Contact"};
        if (i < 0) return new String[] {n, "-"};
        return new String[] {n.substring(0, i), n.substring(i + 1)};
    }
}
