package com.docassistant.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "documents")
public class StoredDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    @Column(name = "uploaded_by", nullable = false)
    private UUID uploadedBy;

    @Column(name = "file_name", nullable = false)
    private String fileName;

    @Column(name = "storage_path", nullable = false)
    private String storagePath;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "page_count")
    private Integer pageCount;

    @Column(name = "chunk_count")
    private Integer chunkCount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DocumentStatus status = DocumentStatus.QUEUED;

    @Column(nullable = false)
    private int progress = 0;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected StoredDocument() {}

    public StoredDocument(UUID workspaceId, UUID uploadedBy, String fileName, String storagePath, long sizeBytes) {
        this.workspaceId = workspaceId;
        this.uploadedBy = uploadedBy;
        this.fileName = fileName;
        this.storagePath = storagePath;
        this.sizeBytes = sizeBytes;
    }

    public UUID getId() { return id; }
    public UUID getWorkspaceId() { return workspaceId; }
    public UUID getUploadedBy() { return uploadedBy; }
    public String getFileName() { return fileName; }
    public String getStoragePath() { return storagePath; }
    public long getSizeBytes() { return sizeBytes; }
    public Integer getPageCount() { return pageCount; }
    public Integer getChunkCount() { return chunkCount; }
    public DocumentStatus getStatus() { return status; }
    public int getProgress() { return progress; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getCreatedAt() { return createdAt; }
}
