package com.docassistant.service;

import com.docassistant.config.AppProperties;
import com.docassistant.dto.Dtos.DocumentResponse;
import com.docassistant.entity.StoredDocument;
import com.docassistant.entity.WorkspaceRole;
import com.docassistant.ingestion.IngestionJobRepository;
import com.docassistant.ingestion.ProgressBroadcaster;
import com.docassistant.repository.StoredDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    private final StoredDocumentRepository repo;
    private final IngestionJobRepository jobs;
    private final ProgressBroadcaster broadcaster;
    private final WorkspaceAccessService access;
    private final Path uploadRoot;

    public DocumentService(StoredDocumentRepository repo, IngestionJobRepository jobs, ProgressBroadcaster broadcaster,
                           WorkspaceAccessService access, AppProperties props) {
        this.repo = repo;
        this.jobs = jobs;
        this.broadcaster = broadcaster;
        this.access = access;
        this.uploadRoot = Path.of(props.storage().uploadDir()).toAbsolutePath().normalize();
    }

    @Transactional
    public DocumentResponse upload(UUID userId, UUID workspaceId, MultipartFile file) {
        access.require(userId, workspaceId, WorkspaceRole.EDITOR);
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No file uploaded");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not read the uploaded file");
        }
        if (bytes.length < 5 || !"%PDF-".equals(new String(bytes, 0, 5, StandardCharsets.ISO_8859_1))) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Only PDF files are supported");
        }

        Path target;
        try {
            Path dir = uploadRoot.resolve(workspaceId.toString());
            Files.createDirectories(dir);
            target = dir.resolve(UUID.randomUUID() + ".pdf");
            Files.write(target, bytes);
        } catch (IOException e) {
            log.error("Could not store upload", e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not store the file");
        }

        StoredDocument doc = repo.saveAndFlush(new StoredDocument(workspaceId, userId,
                sanitize(file.getOriginalFilename()), target.toString(), bytes.length));
        jobs.enqueue(doc.getId());
        return toResponse(doc);
    }

    public List<DocumentResponse> list(UUID userId, UUID workspaceId) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        return repo.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId).stream()
                .map(DocumentService::toResponse).toList();
    }

    public DocumentResponse get(UUID userId, UUID workspaceId, UUID id) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        return toResponse(find(workspaceId, id));
    }

    @Transactional
    public void delete(UUID userId, UUID workspaceId, UUID id) {
        access.require(userId, workspaceId, WorkspaceRole.EDITOR);
        StoredDocument doc = find(workspaceId, id);
        repo.delete(doc); // chunks and jobs are removed by ON DELETE CASCADE
        try {
            Files.deleteIfExists(Path.of(doc.getStoragePath()));
        } catch (IOException e) {
            log.warn("Could not delete file {}", doc.getStoragePath(), e);
        }
    }

    public Resource loadFile(UUID userId, UUID workspaceId, UUID id) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        Path path = Path.of(find(workspaceId, id).getStoragePath());
        if (!Files.exists(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "File no longer exists");
        }
        return new FileSystemResource(path);
    }

    public String fileName(UUID userId, UUID workspaceId, UUID id) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        return find(workspaceId, id).getFileName();
    }

    /** Live ingestion progress for every document in the workspace (SSE event "progress"). */
    public SseEmitter subscribeToProgress(UUID userId, UUID workspaceId) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        return broadcaster.subscribe(workspaceId);
    }

    private StoredDocument find(UUID workspaceId, UUID id) {
        return repo.findByIdAndWorkspaceId(id, workspaceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
    }

    private static String sanitize(String name) {
        if (name == null || name.isBlank()) return "document.pdf";
        String n = name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).strip();
        if (n.isEmpty()) n = "document.pdf";
        return n.length() > 200 ? n.substring(n.length() - 200) : n;
    }

    private static DocumentResponse toResponse(StoredDocument d) {
        return new DocumentResponse(d.getId(), d.getWorkspaceId(), d.getFileName(), d.getSizeBytes(),
                d.getPageCount(), d.getChunkCount(), d.getStatus().name(), d.getProgress(),
                d.getErrorMessage(), d.getCreatedAt());
    }
}
