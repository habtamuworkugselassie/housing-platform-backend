package com.housingplatform.reservation.service;

import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.payment.dto.PaymentVerification;
import com.housingplatform.payment.service.PaymentReferenceOwner;
import com.housingplatform.reservation.domain.ReservationPayment;
import com.housingplatform.reservation.domain.ReservationPayment.Purpose;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.dto.ReservationDtos.CheckoutResponse;
import com.housingplatform.reservation.dto.ReservationDtos.StatusView;
import java.math.BigDecimal;

/**
 * Pays a reservation online through Chapa: a deposit to lock the booths, or the balance. The
 * reference plus the sponsor's email act as the key, since sponsors have no account.
 */
public interface ReservationPaymentService extends PaymentReferenceOwner {

    BigDecimal onlineMax();

    boolean checkoutAvailable();

    BigDecimal depositFor(SponsorshipReservation r);

    BigDecimal outstanding(SponsorshipReservation r);

    /** The reservation as the sponsor may see it: reference + email is the key. */
    StatusView status(String reference, String email, boolean refresh);

    CheckoutResponse startCheckout(
            String reference, String email, Purpose purpose, PaymentChannel method);

    /** Chapa webhooks can be missed; ask about pending checkouts every so often. */
    void reconcilePending();

    void apply(ReservationPayment p, PaymentVerification v);

    SponsorshipReservation loadOwn(String reference, String email);

    StatusView toStatus(SponsorshipReservation r);
}
