package com.housingplatform.publicsupport.rag;

import com.housingplatform.publicsupport.dto.RagSearchHit;
import java.util.List;
import java.util.UUID;

public interface SupportRagVectorStore {

    void upsert(
            UUID id,
            SupportRagSourceType sourceType,
            UUID sourceId,
            int chunkIndex,
            String content,
            String contentHash,
            float[] embedding);

    String findContentHash(SupportRagSourceType sourceType, UUID sourceId, int chunkIndex);

    void delete(SupportRagSourceType sourceType, UUID sourceId);

    List<RagSearchHit> search(float[] queryEmbedding, int limit);

    long count();
}
