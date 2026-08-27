package com.enterprise.llm.orchestrator.service;

import com.enterprise.llm.orchestrator.infra.OpenAiEmbeddingGateway;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class RagContextService {
    private static final Logger logger = LoggerFactory.getLogger(RagContextService.class);

    private final OpenAiEmbeddingGateway embeddingGateway;
    private final JdbcTemplate         jdbcTemplate;
    private final int                  topK;
    private final boolean              ragEnabled;

    public RagContextService(
            OpenAiEmbeddingGateway embeddingGateway,
            JdbcTemplate jdbcTemplate,
            @Value("${app.rag.top-k:5}") int topK,
            @Value("${app.rag.enabled:true}") boolean ragEnabled
    ) {
        this.embeddingGateway = embeddingGateway;
        this.jdbcTemplate     = jdbcTemplate;
        this.topK             = topK;
        this.ragEnabled       = ragEnabled;
    }

    /**
     * Returns top-K relevant document chunks for the given query, or an empty
     * string if RAG is disabled or no chunks match.
     */
    public String retrieveContext(String query) {
        if (!ragEnabled || query == null || query.isBlank()) {
            return "";
        }
        try {
            float[] embedding = embeddingGateway.embed(query);
            if (embedding == null) {
                // Embedding provider is down (circuit open / retries exhausted) — the
                // gateway already logged the cause; degrade to no-context rather than
                // failing the whole chat turn.
                return "";
            }
            String vectorLiteral = toVectorLiteral(embedding);

            List<String> chunks = jdbcTemplate.queryForList(
                    "SELECT content FROM document_chunks " +
                    "WHERE embedding IS NOT NULL " +
                    "ORDER BY embedding <=> ?::vector " +
                    "LIMIT ?",
                    String.class,
                    vectorLiteral, topK
            );

            if (chunks.isEmpty()) {
                return "";
            }
            logger.debug("RAG retrieved {} chunks for query length={}", chunks.size(), query.length());
            return String.join("\n\n---\n\n", chunks);

        } catch (Exception e) {
            // RAG failure must never block the chat response
            logger.warn("RAG context retrieval failed, proceeding without context: {}", e.getMessage());
            return "";
        }
    }

    private String toVectorLiteral(float[] embedding) {
        return "[" + IntStream.range(0, embedding.length)
                .mapToObj(i -> Float.toString(embedding[i]))
                .collect(Collectors.joining(",")) + "]";
    }
}
