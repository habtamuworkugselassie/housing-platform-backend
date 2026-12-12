package com.housingplatform.market.dto;

import com.housingplatform.construction.domain.*;
import com.housingplatform.market.domain.*;
import com.housingplatform.market.repository.*;
import java.util.*;

public record SampleDataSummary(
        int organizations, int listings, int quoteRequests, int orders, int tenders, int bids) {}
