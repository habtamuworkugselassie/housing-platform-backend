package com.housingplatform.publicsupport.dto;

import com.housingplatform.publicsupport.rag.SupportRagSourceType;
import java.util.UUID;

public record RagSearchHit(
        SupportRagSourceType sourceType,
        UUID sourceId,
        int chunkIndex,
        String content,
        double distance) {}
