package com.enterprise.llm.orchestrator.service;

import com.enterprise.llm.common.exception.AiProcessingException;
import com.enterprise.llm.orchestrator.infra.OpenAiChatGateway;
import com.enterprise.llm.orchestrator.model.ChatRequest;
import com.enterprise.llm.orchestrator.model.ChatResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

@Service
public class DefaultChatService implements ChatService {
    private static final Logger logger = LoggerFactory.getLogger(DefaultChatService.class);

    private final OpenAiChatGateway         chatGateway;
    private final ConversationMemoryService memoryService;
    private final RagContextService         ragContextService;
    private final AgentToolService          agentToolService;
    private final String                    modelName;
    private final boolean                   agentsEnabled;

    public DefaultChatService(
            OpenAiChatGateway chatGateway,
            ConversationMemoryService memoryService,
            RagContextService ragContextService,
            AgentToolService agentToolService,
            @Value("${spring.ai.openai.chat.options.model:gpt-4}") String modelName,
            @Value("${app.features.agents-enabled:false}") boolean agentsEnabled
    ) {
        this.chatGateway        = chatGateway;
        this.memoryService      = memoryService;
        this.ragContextService  = ragContextService;
        this.agentToolService   = agentToolService;
        this.modelName          = modelName;
        this.agentsEnabled      = agentsEnabled;
    }

    @Override
    public ChatResponse processChat(ChatRequest request) {
        logger.info("Processing chat: sessionId={}, messageLength={}",
                request.sessionId(), request.message().length());
        try {
            Prompt prompt = buildPrompt(request);

            org.springframework.ai.chat.model.ChatResponse aiResponse = chatGateway.call(prompt);
            String responseText = aiResponse.getResult().getOutput().getText();

            memoryService.save(request.sessionId(), "user",      request.message());
            memoryService.save(request.sessionId(), "assistant", responseText);

            int tokens = resolveTokenCount(aiResponse, request.message(), responseText);
            logger.info("Chat complete: sessionId={}, model={}, tokens={}",
                    request.sessionId(), modelName, tokens);

            return new ChatResponse(request.sessionId(), responseText, modelName, tokens, Instant.now());

        } catch (AiProcessingException e) {
            throw e;
        } catch (Exception e) {
            logger.error("LLM call failed: sessionId={}", request.sessionId(), e);
            throw new AiProcessingException("Failed to process chat request: " + e.getMessage(), e);
        }
    }

    @Override
    public Flux<String> streamChat(ChatRequest request) {
        logger.info("Streaming chat: sessionId={}, messageLength={}",
                request.sessionId(), request.message().length());

        Prompt prompt = buildPrompt(request);
        StringBuilder fullResponse = new StringBuilder();

        return chatGateway.stream(prompt)
                .mapNotNull(chunk -> {
                    var result = chunk.getResult();
                    return (result != null && result.getOutput() != null) ? result.getOutput().getText() : null;
                })
                .filter(text -> text != null && !text.isEmpty())
                .doOnNext(fullResponse::append)
                .doOnComplete(() -> {
                    memoryService.save(request.sessionId(), "user", request.message());
                    memoryService.save(request.sessionId(), "assistant", fullResponse.toString());
                    logger.info("Stream complete: sessionId={}, responseLength={}",
                            request.sessionId(), fullResponse.length());
                })
                .onErrorMap(e -> !(e instanceof AiProcessingException),
                        e -> new AiProcessingException("Failed to stream chat response: " + e.getMessage(), e));
    }

    private Prompt buildPrompt(ChatRequest request) {
        List<Message> history = memoryService.loadHistory(request.sessionId());
        String ragContext = ragContextService.retrieveContext(request.message());

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(buildSystemPrompt(ragContext)));
        messages.addAll(history);
        messages.add(new UserMessage(request.message()));

        if (!agentsEnabled) {
            return new Prompt(messages);
        }
        return new Prompt(messages, toolOptions());
    }

    private ChatOptions toolOptions() {
        ToolCallback[] callbacks = MethodToolCallbackProvider.builder()
                .toolObjects(agentToolService)
                .build()
                .getToolCallbacks();
        return ToolCallingChatOptions.builder()
                .toolCallbacks(callbacks)
                .internalToolExecutionEnabled(true)
                .build();
    }

    private String buildSystemPrompt(String ragContext) {
        StringBuilder sb = new StringBuilder(
                "You are a helpful enterprise AI assistant. " +
                "Be concise, accurate, and professional.");
        if (ragContext != null && !ragContext.isBlank()) {
            sb.append("\n\nRelevant context from the knowledge base:\n").append(ragContext);
        }
        return sb.toString();
    }

    private int resolveTokenCount(org.springframework.ai.chat.model.ChatResponse aiResponse, String input, String output) {
        if (aiResponse.getMetadata() != null) {
            Usage usage = aiResponse.getMetadata().getUsage();
            if (usage != null && usage.getTotalTokens() != null && usage.getTotalTokens() > 0) {
                return usage.getTotalTokens();
            }
        }
        // Provider didn't report usage (e.g. a mocked or non-conforming response) — fall
        // back to a rough character-based estimate rather than reporting zero.
        return estimateTokens(input, output);
    }

    // Approximate: ~4 characters per token for English text
    private int estimateTokens(String input, String output) {
        return Math.max(1, (input.length() + output.length()) / 4);
    }
}
