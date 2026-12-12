package com.housingplatform.reservation.service;

import com.housingplatform.exhibition.domain.ExhibitionInterest;
import java.time.LocalDateTime;

/**
 * Turns leads into reservations: an exhibitor or partner lead that chose a package and never
 * reserved gets the "Reserve your place" email after a few business days, once more a week later,
 * then nothing. A reservation on the lead's organization or email, an outreach opt-out or bounce,
 * or a manual invitation in the meantime all count.
 */
public interface LeadNudgeService {

    void tick();

    /** Sends every nudge due at {@code now}; returns how many went out. */
    int run(LocalDateTime now);

    boolean due(ExhibitionInterest lead, LocalDateTime now);
}
