package com.docassistant.controller;

import com.docassistant.dto.Dtos.ChatRequest;
import com.docassistant.dto.Dtos.FeedbackRequest;
import com.docassistant.dto.Dtos.MessageResponse;
import com.docassistant.dto.Dtos.SessionResponse;
import com.docassistant.entity.ChatSession;
import com.docassistant.rag.RagService;
import com.docassistant.service.ChatService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/chat")
public class ChatController {

    private final ChatService chat;
    private final RagService rag;
    private final Executor chatExecutor;

    public ChatController(ChatService chat, RagService rag, @Qualifier("chatExecutor") Executor chatExecutor) {
        this.chat = chat;
        this.rag = rag;
        this.chatExecutor = chatExecutor;
    }


    @PostMapping("/stream")
    public SseEmitter stream(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                             @Valid @RequestBody ChatRequest request) {
        ChatSession session = chat.resolveSession(userId, workspaceId, request.sessionId(), request.question());
        SseEmitter emitter = new SseEmitter(5 * 60 * 1000L);
        chatExecutor.execute(() -> rag.streamAnswer(userId, workspaceId, session, request, emitter));
        return emitter;
    }

    @GetMapping("/sessions")
    public List<SessionResponse> sessions(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId) {
        return chat.listSessions(userId, workspaceId);
    }

    @GetMapping("/sessions/{sessionId}/messages")
    public List<MessageResponse> messages(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                                          @PathVariable UUID sessionId) {
        return chat.listMessages(userId, workspaceId, sessionId);
    }

    @DeleteMapping("/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSession(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                              @PathVariable UUID sessionId) {
        chat.deleteSession(userId, workspaceId, sessionId);
    }

    @PutMapping("/messages/{messageId}/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void feedback(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                         @PathVariable UUID messageId, @Valid @RequestBody FeedbackRequest request) {
        chat.setFeedback(userId, workspaceId, messageId, request.rating(), request.comment());
    }
}
