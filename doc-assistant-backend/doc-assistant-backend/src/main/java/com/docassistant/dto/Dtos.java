package com.docassistant.dto;

import com.docassistant.entity.WorkspaceRole;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Dtos {

    private Dtos() {}

    // ---------- auth ----------
    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotBlank @Size(max = 100) String displayName) {}

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

    public record UserResponse(UUID id, String email, String displayName) {}

    public record AuthResponse(String token, UserResponse user) {}

    // ---------- workspaces ----------
    public record WorkspaceRequest(@NotBlank @Size(max = 120) String name) {}

    public record WorkspaceResponse(UUID id, String name, String role, Instant createdAt) {}

    public record MemberRequest(@NotBlank @Email String email, @NotNull WorkspaceRole role) {}

    public record MemberResponse(UUID userId, String email, String displayName, String role, Instant joinedAt) {}

    // ---------- documents ----------
    public record DocumentResponse(
            UUID id, UUID workspaceId, String fileName, long sizeBytes, Integer pageCount, Integer chunkCount,
            String status, int progress, String errorMessage, Instant createdAt) {}

    // ---------- chat ----------
    public record ChatRequest(
            UUID sessionId,
            @NotBlank @Size(max = 4000) String question,
            List<UUID> documentIds) {}

    /** One retrieved passage. "passage" is the full chunk text so the UI can highlight it on the PDF page. */
    public record SourceDto(int index, UUID documentId, String fileName, int page, String snippet,
                            String passage, double score, Double rerankScore) {}

    public record SessionResponse(UUID id, String title, Instant createdAt) {}

    public record MessageResponse(UUID id, String role, String content, List<SourceDto> sources,
                                  String rewrittenQuery, Integer feedback, Instant createdAt) {}

    public record FeedbackRequest(@Min(-1) @Max(1) int rating, @Size(max = 1000) String comment) {}

    // ---------- evaluation ----------
    public record EvalCaseRequest(
            @NotBlank @Size(max = 2000) String question,
            @Size(max = 4000) String expectedAnswer,
            UUID expectedDocumentId,
            @Min(1) Integer expectedPage) {}

    public record EvalCaseResponse(UUID id, String question, String expectedAnswer,
                                   UUID expectedDocumentId, Integer expectedPage, Instant createdAt) {}

    public record EvalRunRequest(
            @Size(max = 200) String name,
            List<String> pipelines,
            @Min(1) @Max(20) Integer topK,
            Boolean judge) {}

    public record EvalRunResponse(UUID id, String name, List<String> pipelines, int topK, boolean judge,
                                  String status, int totalItems, int completedItems, String errorMessage,
                                  Instant createdAt, Instant finishedAt) {}

    public record PipelineSummary(String pipeline, int cases, Double recall, Double mrr,
                                  Double faithfulness, Double relevance, Double avgLatencyMs) {}

    public record EvalResultResponse(UUID caseId, String pipeline, String question, Double recall, Double mrr,
                                     Double faithfulness, Double relevance, long latencyMs,
                                     JsonNode retrieved, String answer) {}

    public record EvalRunDetail(EvalRunResponse run, List<PipelineSummary> summary,
                                List<EvalResultResponse> results) {}
}
