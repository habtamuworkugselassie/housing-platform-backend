package com.housingplatform.reservation.service;

import com.housingplatform.reservation.dto.ReservationDtos.ExhibitorCard;
import java.util.List;

/**
 * The public "who is exhibiting" list: every organization with an active, approved sponsorship
 * (paid reservations create one; admins can assign one by hand), with its booths from the
 * reservation that paid. Logos are the approved ones only.
 */
public interface ExhibitorDirectoryService {

    List<ExhibitorCard> list();
}
