package com.docassistant.controller;

import com.docassistant.dto.Dtos.DocumentResponse;
import com.docassistant.service.DocumentService;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/documents")
public class DocumentController {

    private final DocumentService documents;

    public DocumentController(DocumentService documents) {
        this.documents = documents;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DocumentResponse upload(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                                   @RequestParam("file") MultipartFile file) {
        return documents.upload(userId, workspaceId, file);
    }

    @GetMapping
    public List<DocumentResponse> list(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId) {
        return documents.list(userId, workspaceId);
    }

    @GetMapping("/events")
    public SseEmitter events(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId) {
        return documents.subscribeToProgress(userId, workspaceId);
    }

    @GetMapping("/{id}")
    public DocumentResponse get(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                                @PathVariable UUID id) {
        return documents.get(userId, workspaceId, id);
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<Resource> file(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                                         @PathVariable UUID id) {
        Resource resource = documents.loadFile(userId, workspaceId, id);
        String name = documents.fileName(userId, workspaceId, id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(name, StandardCharsets.UTF_8).build().toString())
                .body(resource);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId, @PathVariable UUID id) {
        documents.delete(userId, workspaceId, id);
    }
}
