package com.enterprise.llm.orchestrator.infra;

import com.enterprise.llm.common.exception.AiProcessingException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

/**
 * Thin resilience boundary around the outbound call to the LLM provider. Isolated in its
 * own Spring bean (rather than annotated methods on DefaultChatService) so that
 * Resilience4j's proxy-based AOP actually applies — annotations on a method called via
 * self-invocation from within the same class are silently ignored by Spring AOP, and this
 * also keeps retries scoped to just the provider call rather than the surrounding
 * RAG-lookup / conversation-memory side effects.
 */
@Component
public class OpenAiChatGateway {
    private static final Logger logger = LoggerFactory.getLogger(OpenAiChatGateway.class);

    private final ChatModel chatModel;

    public OpenAiChatGateway(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    @CircuitBreaker(name = "openai-chat", fallbackMethod = "callFallback")
    @Retry(name = "openai-chat")
    public ChatResponse call(Prompt prompt) {
        return chatModel.call(prompt);
    }

    @SuppressWarnings("unused") // invoked reflectively by Resilience4j on failure
    private ChatResponse callFallback(Prompt prompt, Throwable throwable) {
        logger.error("OpenAI chat call failed after retries, circuit may be open: {}", throwable.getMessage());
        throw new AiProcessingException(
                "The AI assistant is temporarily unavailable, please try again shortly.", throwable);
    }

    /**
     * Streaming responses are not retried mid-stream (partial output would be duplicated);
     * the circuit breaker still short-circuits new stream requests once the breaker is open.
     */
    @CircuitBreaker(name = "openai-chat", fallbackMethod = "streamFallback")
    public Flux<ChatResponse> stream(Prompt prompt) {
        return chatModel.stream(prompt);
    }

    @SuppressWarnings("unused")
    private Flux<ChatResponse> streamFallback(Prompt prompt, Throwable throwable) {
        logger.error("OpenAI chat stream failed, circuit may be open: {}", throwable.getMessage());
        return Flux.error(new AiProcessingException(
                "The AI assistant is temporarily unavailable, please try again shortly.", throwable));
    }
}
