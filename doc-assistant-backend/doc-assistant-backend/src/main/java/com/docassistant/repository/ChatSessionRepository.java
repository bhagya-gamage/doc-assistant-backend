package com.docassistant.repository;

import com.docassistant.entity.ChatSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChatSessionRepository extends JpaRepository<ChatSession, UUID> {
    List<ChatSession> findByUserIdAndWorkspaceIdOrderByCreatedAtDesc(UUID userId, UUID workspaceId);
    Optional<ChatSession> findByIdAndUserIdAndWorkspaceId(UUID id, UUID userId, UUID workspaceId);
}
