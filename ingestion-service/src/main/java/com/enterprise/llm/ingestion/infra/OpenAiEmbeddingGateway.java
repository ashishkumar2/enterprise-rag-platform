package com.enterprise.llm.ingestion.infra;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.List;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

/**
 * Resilience boundary around outbound embedding calls made during document ingestion.
 * Kept in its own bean so Resilience4j's proxy-based AOP is honoured — annotations on a
 * method called via self-invocation from within the same class are silently ignored.
 * Unlike the chat path, a failed batch here must surface to the caller (DocumentIngestionService
 * marks the whole document FAILED) rather than degrading silently.
 */
@Component
public class OpenAiEmbeddingGateway {

    private final EmbeddingModel embeddingModel;

    public OpenAiEmbeddingGateway(EmbeddingModel embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    @CircuitBreaker(name = "openai-embedding")
    @Retry(name = "openai-embedding")
    public List<float[]> embed(List<String> texts) {
        return embeddingModel.embed(texts);
    }
}
