package com.housingplatform.publicsupport.rag;

public interface SupportRagVectorRetrievalService {

    boolean isEnabled();

    /**
     * Semantic search over indexed chunks; returns a block suitable for the LLM system prompt, or
     * empty if disabled / no API key / no index.
     */
    String retrieveFormatted(String userMessage);
}
