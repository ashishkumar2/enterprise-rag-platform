package com.enterprise.llm.orchestrator.api;

import com.enterprise.llm.orchestrator.model.ChatRequest;
import com.enterprise.llm.orchestrator.model.ChatResponse;
import com.enterprise.llm.orchestrator.service.ChatService;
import com.enterprise.llm.orchestrator.service.ConversationMemoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/chat")
@Tag(name = "Chat", description = "RAG-powered conversational chat")
public class ChatController {
    private final ChatService chatService;
    private final ConversationMemoryService memoryService;

    public ChatController(ChatService chatService, ConversationMemoryService memoryService) {
        this.chatService   = chatService;
        this.memoryService = memoryService;
    }

    @PostMapping
    @Operation(summary = "Send a chat message and get the full response once generation completes")
    public ResponseEntity<ChatResponse> chat(@Valid @RequestBody ChatRequest request) {
        return ResponseEntity.ok(chatService.processChat(request));
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Send a chat message and stream the response as server-sent events")
    public Flux<String> chatStream(@Valid @RequestBody ChatRequest request) {
        return chatService.streamChat(request);
    }

    @GetMapping("/history/{sessionId}")
    @Operation(summary = "Retrieve the stored conversation history for a session")
    public ResponseEntity<List<ConversationMemoryService.StoredMessage>> history(
            @PathVariable String sessionId
    ) {
        return ResponseEntity.ok(memoryService.getStoredHistory(sessionId));
    }
}
