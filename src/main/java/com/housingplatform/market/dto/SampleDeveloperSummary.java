package com.housingplatform.market.dto;

import com.housingplatform.construction.domain.*;
import com.housingplatform.market.domain.*;
import com.housingplatform.market.repository.*;
import java.util.*;

public record SampleDeveloperSummary(int projects, int boqs, int orders, int tenders) {}
