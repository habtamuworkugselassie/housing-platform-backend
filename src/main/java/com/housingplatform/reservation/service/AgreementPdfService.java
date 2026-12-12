package com.housingplatform.reservation.service;

import com.housingplatform.reservation.domain.SponsorshipReservation;

/**
 * Fills the exhibitor participation agreement (English or Amharic edition) with a reservation's
 * details: the parties, the booths held, the price breakdown and the payment schedule, and marks
 * the booths on the floor plan on page 2. The blank template PDFs stay the single source of the
 * layout; this class only writes into their blanks, so the printed contract looks exactly like the
 * one the team hands out.
 */
public interface AgreementPdfService {

    /** The filled agreement as PDF bytes; {@code am} picks the Amharic edition. */
    byte[] render(SponsorshipReservation r, boolean am);
}
