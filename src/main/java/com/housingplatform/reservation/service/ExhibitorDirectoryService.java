package com.housingplatform.reservation.service;

import com.housingplatform.reservation.dto.ReservationDtos.BoothExhibitor;
import com.housingplatform.reservation.dto.ReservationDtos.ExhibitorCard;
import java.util.List;
import java.util.Map;

/**
 * The public "who is exhibiting" list: every organization with an active, approved sponsorship
 * (paid reservations create one; admins can assign one by hand), with its booths from the
 * reservation that paid. Logos are the approved ones only.
 */
public interface ExhibitorDirectoryService {

    List<ExhibitorCard> list();

    /**
     * Who holds each booth, keyed by booth code, for the public floor plan. Covers the same
     * organizations the directory shows (an active, approved sponsorship with a paid reservation),
     * so no tentative hold is named. Booths with no confirmed exhibitor are absent from the map.
     */
    Map<String, BoothExhibitor> boothOwners();
}
