package com.enterprise.llm.ingestion.service;

import com.enterprise.llm.ingestion.infra.OpenAiEmbeddingGateway;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class EmbeddingService {

    private final OpenAiEmbeddingGateway embeddingGateway;
    private final int                    batchSize;

    public EmbeddingService(
            OpenAiEmbeddingGateway embeddingGateway,
            @Value("${app.embedding.batch-size:100}") int batchSize
    ) {
        this.embeddingGateway = embeddingGateway;
        this.batchSize        = batchSize;
    }

    /**
     * Embeds a list of text chunks in batches, returning one embedding per chunk.
     * Retries and circuit-breaking for transient provider failures are handled by
     * {@link OpenAiEmbeddingGateway}; a batch that still fails propagates to the caller.
     */
    public List<float[]> embedAll(List<String> texts) {
        List<float[]> results = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += batchSize) {
            List<String> batch = texts.subList(i, Math.min(i + batchSize, texts.size()));
            results.addAll(embeddingGateway.embed(batch));
        }
        return results;
    }
}
