package com.enterprise.llm.orchestrator.service;

import com.enterprise.llm.orchestrator.model.ChatRequest;
import com.enterprise.llm.orchestrator.model.ChatResponse;
import reactor.core.publisher.Flux;

public interface ChatService {
    ChatResponse processChat(ChatRequest request);

    /** Streams the assistant's reply as it is generated, token chunk by token chunk. */
    Flux<String> streamChat(ChatRequest request);
}
