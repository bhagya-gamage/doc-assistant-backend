package com.docassistant.service;

import com.docassistant.dto.Dtos.MessageResponse;
import com.docassistant.dto.Dtos.SessionResponse;
import com.docassistant.dto.Dtos.SourceDto;
import com.docassistant.entity.ChatMessage;
import com.docassistant.entity.ChatSession;
import com.docassistant.entity.WorkspaceRole;
import com.docassistant.repository.ChatMessageRepository;
import com.docassistant.repository.ChatSessionRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
public class ChatService {

    /** A thumbs-up answer turned into a labelled example (used to grow the eval set). */
    public record LabeledExample(String question, String answer, UUID documentId, Integer page) {}

    private final ChatSessionRepository sessions;
    private final ChatMessageRepository messages;
    private final WorkspaceAccessService access;
    private final ObjectMapper mapper;

    public ChatService(ChatSessionRepository sessions, ChatMessageRepository messages,
                       WorkspaceAccessService access, ObjectMapper mapper) {
        this.sessions = sessions;
        this.messages = messages;
        this.access = access;
        this.mapper = mapper;
    }

    /** Returns the user's session (ownership checked) or creates a new one titled after the question. */
    @Transactional
    public ChatSession resolveSession(UUID userId, UUID workspaceId, UUID sessionId, String question) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        if (sessionId == null) {
            String title = question.strip().replaceAll("\\s+", " ");
            if (title.length() > 60) title = title.substring(0, 60) + "...";
            return sessions.save(new ChatSession(workspaceId, userId, title));
        }
        return sessions.findByIdAndUserIdAndWorkspaceId(sessionId, userId, workspaceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Chat session not found"));
    }

    @Transactional(readOnly = true)
    public List<ChatMessage> recentHistory(UUID sessionId, int limit) {
        if (limit <= 0) return List.of();
        List<ChatMessage> latest = new ArrayList<>(
                messages.findBySessionIdOrderByCreatedAtDesc(sessionId, PageRequest.of(0, limit)));
        Collections.reverse(latest);
        return latest;
    }

    @Transactional
    public ChatMessage saveMessage(UUID sessionId, String role, String content, List<SourceDto> sources,
                                   String rewrittenQuery) {
        String json = null;
        if (sources != null && !sources.isEmpty()) {
            try {
                json = mapper.writeValueAsString(sources);
            } catch (JsonProcessingException e) {
                json = null;
            }
        }
        return messages.save(new ChatMessage(sessionId, role, content, json, rewrittenQuery));
    }

    @Transactional(readOnly = true)
    public List<SessionResponse> listSessions(UUID userId, UUID workspaceId) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        return sessions.findByUserIdAndWorkspaceIdOrderByCreatedAtDesc(userId, workspaceId).stream()
                .map(s -> new SessionResponse(s.getId(), s.getTitle(), s.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MessageResponse> listMessages(UUID userId, UUID workspaceId, UUID sessionId) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        sessions.findByIdAndUserIdAndWorkspaceId(sessionId, userId, workspaceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Chat session not found"));
        return messages.findBySessionIdOrderByCreatedAtAsc(sessionId).stream()
                .map(m -> new MessageResponse(m.getId(), m.getRole(), m.getContent(),
                        parseSources(m.getSourcesJson()), m.getRewrittenQuery(), m.getFeedback(), m.getCreatedAt()))
                .toList();
    }

    @Transactional
    public void deleteSession(UUID userId, UUID workspaceId, UUID sessionId) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        ChatSession s = sessions.findByIdAndUserIdAndWorkspaceId(sessionId, userId, workspaceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Chat session not found"));
        sessions.delete(s); // messages removed by ON DELETE CASCADE
    }

    /** rating: 1 = thumbs up, -1 = thumbs down, 0 = clear. */
    @Transactional
    public void setFeedback(UUID userId, UUID workspaceId, UUID messageId, int rating, String comment) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        ChatMessage m = loadOwnedMessage(userId, workspaceId, messageId);
        if (!"assistant".equals(m.getRole())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Feedback applies to assistant answers only");
        }
        m.setFeedback(rating == 0 ? null : rating);
        m.setFeedbackComment(rating == 0 || comment == null || comment.isBlank() ? null : comment.strip());
    }

    @Transactional(readOnly = true)
    public LabeledExample labeledExample(UUID userId, UUID workspaceId, UUID messageId) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        ChatMessage m = loadOwnedMessage(userId, workspaceId, messageId);
        if (m.getFeedback() == null || m.getFeedback() != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Only answers with a thumbs-up can become test cases");
        }
        String question = m.getRewrittenQuery();
        if (question == null) {
            List<ChatMessage> all = messages.findBySessionIdOrderByCreatedAtAsc(m.getSessionId());
            for (int i = 0; i < all.size() && question == null; i++) {
                if (all.get(i).getId().equals(m.getId())) {
                    for (int j = i - 1; j >= 0; j--) {
                        if ("user".equals(all.get(j).getRole())) {
                            question = all.get(j).getContent();
                            break;
                        }
                    }
                    break;
                }
            }
        }
        if (question == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not find the question for this answer");
        }
        List<SourceDto> sources = parseSources(m.getSourcesJson());
        SourceDto first = sources.isEmpty() ? null : sources.get(0);
        return new LabeledExample(question, m.getContent(),
                first == null ? null : first.documentId(), first == null ? null : first.page());
    }

    private ChatMessage loadOwnedMessage(UUID userId, UUID workspaceId, UUID messageId) {
        ChatMessage m = messages.findById(messageId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found"));
        sessions.findByIdAndUserIdAndWorkspaceId(m.getSessionId(), userId, workspaceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found"));
        return m;
    }

    private List<SourceDto> parseSources(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return mapper.readValue(json, new TypeReference<List<SourceDto>>() {});
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }
}
