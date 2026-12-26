package com.housingplatform.publicsupport.service;

/**
 * Retrieval layer for public support chat: pulls live snippets from properties, organizations (all
 * marketplace types when relevant), optional ranked directory sections, and active exhibition
 * sponsorship packages so the LLM can ground answers in current DB state. Optional pgvector
 * semantic index (see VECTOR_RAG_HITS) reduces repeated SQL when enabled.
 */
public interface SupportChatRagContextService {

    String buildContextBlock(String userMessage);

    /** Short plain-text hints for the rule-based fallback when no LLM is configured. */
    String buildFallbackHints(String userMessage);
}
