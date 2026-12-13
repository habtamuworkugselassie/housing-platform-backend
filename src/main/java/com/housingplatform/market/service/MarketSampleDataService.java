package com.housingplatform.market.service;

import com.housingplatform.construction.domain.*;
import com.housingplatform.market.domain.*;
import com.housingplatform.market.dto.SampleDataSummary;
import com.housingplatform.market.dto.SampleDeveloperSummary;
import com.housingplatform.market.dto.SamplePreview;
import com.housingplatform.market.repository.*;
import java.util.*;

/**
 * Demonstration data for the marketplace: sample sellers with products and services, a buyer with a
 * quote request and orders, and two tenders (one open with a sealed bid, one awarded). Everything
 * is tagged so it can be removed again in one call. Organizations carry the {@code sample} flag the
 * public site already shows as a badge.
 */
public interface MarketSampleDataService {

    boolean present();

    SampleDataSummary seed();

    /**
     * Adds construction projects, bills of quantities, supplier orders and a tender to Dream Teams
     * Trading PLC.
     */
    SampleDeveloperSummary seedDeveloper();

    boolean developerDemoPresent();

    /** What {@link #remove()} would delete and what it would keep, without changing anything. */
    SamplePreview preview();

    /**
     * Removes the sample data only: records carrying the sample marks. A sample record that a real
     * customer has submitted something against (an order, a quote request or a bid) is kept and
     * reported by {@link #preview()}; nothing a real customer submitted is deleted.
     */
    SampleDataSummary remove();
}
