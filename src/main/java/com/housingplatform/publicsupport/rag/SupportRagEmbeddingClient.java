package com.housingplatform.publicsupport.rag;

/** OpenAI-compatible embeddings API (same base URL / key as support chat LLM). */
public interface SupportRagEmbeddingClient {

    float[] embed(String input);

    boolean isConfigured();

    int dimension();
}
