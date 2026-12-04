package com.docassistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Storage storage, Ai ai, Rag rag, Ingestion ingestion, Eval eval, Cors cors) {

    public record Jwt(String secret, long expirationMinutes) {}

    public record Storage(String uploadDir) {}

    public record Ai(String baseUrl, String apiKey, String embeddingModel, String chatModel,
                     String rerankModel, boolean jsonMode, int embeddingBatchSize) {}

    public record Rag(int chunkSize, int chunkOverlap, int topK, int candidates, double minScore,
                      double rerankMinScore, int historyMessages, SearchMode searchMode,
                      boolean rerankEnabled, boolean rewriteEnabled) {}

    public record Ingestion(long pollMs, int concurrency, int maxAttempts, int staleMinutes) {}

    public record Eval(int maxCases) {}

    public record Cors(List<String> allowedOrigins) {}
}
