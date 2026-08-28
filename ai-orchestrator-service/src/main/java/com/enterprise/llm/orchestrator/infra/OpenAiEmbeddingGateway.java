package com.enterprise.llm.orchestrator.infra;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

/**
 * Resilience boundary around outbound embedding calls used for RAG retrieval. Kept in a
 * separate bean so Resilience4j's proxy-based AOP is honoured (see OpenAiChatGateway).
 * A failure here must never take down a chat request — the fallback returns null so the
 * caller can degrade to answering without retrieved context, matching the existing
 * RagContextService behaviour of never blocking chat on RAG failures.
 */
@Component
public class OpenAiEmbeddingGateway {
    private static final Logger logger = LoggerFactory.getLogger(OpenAiEmbeddingGateway.class);

    private final EmbeddingModel embeddingModel;

    public OpenAiEmbeddingGateway(EmbeddingModel embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    @CircuitBreaker(name = "openai-embedding", fallbackMethod = "embedFallback")
    @Retry(name = "openai-embedding")
    public float[] embed(String text) {
        return embeddingModel.embed(text);
    }

    @SuppressWarnings("unused")
    private float[] embedFallback(String text, Throwable throwable) {
        logger.warn("Embedding call failed after retries, circuit may be open: {}", throwable.getMessage());
        return null;
    }
}
