package com.housingplatform.market.service;

import com.housingplatform.market.domain.Tender;

/**
 * Closes submissions at the deadline, opens bids at the opening time, reminds invitees 48 h before.
 */
public interface TenderScheduler {

    void tick();

    void remind(Tender t);
}
