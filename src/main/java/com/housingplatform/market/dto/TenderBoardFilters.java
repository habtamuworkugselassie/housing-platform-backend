package com.housingplatform.market.dto;

import com.housingplatform.market.domain.*;
import com.housingplatform.market.dto.TenderDtos.*;
import com.housingplatform.market.repository.*;
import java.util.*;

public record TenderBoardFilters(
        String category, String region, String q, Tender.Status status, UUID developerId) {
    public TenderBoardFilters(String category, String region, String q, Tender.Status status) {
        this(category, region, q, status, null);
    }
}
