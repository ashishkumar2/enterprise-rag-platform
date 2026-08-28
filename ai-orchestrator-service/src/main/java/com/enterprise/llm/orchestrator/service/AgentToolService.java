package com.enterprise.llm.orchestrator.service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Service;

/**
 * Tools exposed to the LLM when {@code app.features.agents-enabled} is turned on
 * (FEATURE_AGENTS_ENABLED). The model decides when to invoke these during a single chat
 * turn; Spring AI handles the request/response tool-call loop transparently once the
 * callbacks built from this class are attached to the outbound Prompt.
 *
 * This is intentionally a small, read-only tool surface for the initial cut of the
 * agents feature — see the architecture review for the recommended path to a broader
 * tool registry (multi-step planning, write actions with approval gates, etc).
 */
@Service
public class AgentToolService {
    private static final Logger logger = LoggerFactory.getLogger(AgentToolService.class);

    private final RagContextService ragContextService;

    public AgentToolService(RagContextService ragContextService) {
        this.ragContextService = ragContextService;
    }

    @Tool(name = "search_knowledge_base",
          description = "Search the enterprise knowledge base for document chunks relevant to a query. " +
                  "Use this when the user asks about internal documents, policies, or previously ingested " +
                  "content and the answer isn't already available in the conversation.")
    public String searchKnowledgeBase(String query) {
        logger.debug("Agent tool invoked: search_knowledge_base, queryLength={}", query.length());
        String context = ragContextService.retrieveContext(query);
        return context.isBlank() ? "No relevant documents found." : context;
    }

    @Tool(name = "get_current_datetime",
          description = "Return the current date and time in UTC. Use this when the user asks what " +
                  "day, date, or time it is, or needs a timestamp for something they're writing.")
    public String getCurrentDateTime() {
        logger.debug("Agent tool invoked: get_current_datetime");
        return OffsetDateTime.now(ZoneOffset.UTC).toString();
    }
}
