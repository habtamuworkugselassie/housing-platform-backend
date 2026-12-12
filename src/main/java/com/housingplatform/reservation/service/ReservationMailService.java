package com.housingplatform.reservation.service;

import com.housingplatform.exhibition.domain.ExhibitionInterest;
import com.housingplatform.reservation.domain.ReservationPayment;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.shared.mail.BrandedMail;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;

/**
 * Emails around a reservation: the confirmation with the agreement and package PDFs and the bank
 * details, the team notice, and the follow-up reminder. Sent off the request thread; failures are
 * logged only.
 */
public interface ReservationMailService {

    void sendConfirmation(SponsorshipReservation r, boolean markAgreementSent);

    void sendConfirmation(SponsorshipReservation r, boolean markAgreementSent, boolean notifyTeam);

    void sendPaymentReceipt(SponsorshipReservation r, ReservationPayment p);

    void sendReminder(SponsorshipReservation r);

    BrandedMail confirmation(SponsorshipReservation r);

    /**
     * An admin invites a lead to reserve; the link lands on the form with everything prefilled. The
     * mail is built on the caller's thread (inside its transaction, so the lazy package and
     * organization load safely) and only the SMTP call is deferred: handing the entity itself to an
     * async thread shared the open Hibernate session across threads and failed the request's
     * commit.
     */
    void sendReserveInvite(ExhibitionInterest lead);

    BrandedMail reserveInvite(ExhibitionInterest lead);

    void sendPaymentDue(SponsorshipReservation r);

    BrandedMail paymentDue(SponsorshipReservation r);

    BrandedMail reminder(SponsorshipReservation r);

    BrandedMail teamNotice(SponsorshipReservation r);

    static String money(BigDecimal v) {
        if (v == null) return "0";
        NumberFormat f = NumberFormat.getIntegerInstance(Locale.UK);
        return f.format(v.setScale(0, java.math.RoundingMode.HALF_UP));
    }
}
