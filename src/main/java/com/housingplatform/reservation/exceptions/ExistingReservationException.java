package com.housingplatform.reservation.exceptions;

import com.housingplatform.reservation.domain.SponsorshipReservation;
import java.util.List;
import lombok.Getter;

/**
 * An organization (or contact) already has an open reservation: one organization holds one
 * reservation, which it updates instead of adding a second. The handler answers 409 with the
 * existing reservation's summary so the form can offer to update it.
 */
@Getter
public class ExistingReservationException extends RuntimeException {

    private final String reference;
    private final String email;
    private final String packageName;
    private final String status;
    private final List<String> boothCodes;

    public ExistingReservationException(SponsorshipReservation existing, List<String> boothCodes) {
        super(
                "This organization already has reservation "
                        + existing.getReference()
                        + " ("
                        + existing.getPackageName()
                        + "). Update that reservation instead of creating another.");
        this.reference = existing.getReference();
        this.email = existing.getEmail();
        this.packageName = existing.getPackageName();
        this.status = existing.getStatus().name();
        this.boothCodes = boothCodes;
    }
}
