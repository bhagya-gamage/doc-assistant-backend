package com.docassistant.repository;

import com.docassistant.entity.StoredDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StoredDocumentRepository extends JpaRepository<StoredDocument, UUID> {
    List<StoredDocument> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);
    Optional<StoredDocument> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
}
