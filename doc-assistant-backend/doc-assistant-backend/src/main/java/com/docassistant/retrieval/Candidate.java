package com.docassistant.retrieval;

import java.util.UUID;

public record Candidate(UUID chunkId, UUID documentId, String fileName, int page, int chunkIndex,
                        String content, double vectorScore, double fusedScore, Double rerankScore) {

    public Candidate withFused(double fused) {
        return new Candidate(chunkId, documentId, fileName, page, chunkIndex, content, vectorScore, fused, rerankScore);
    }

    public Candidate withRerank(Double rerank) {
        return new Candidate(chunkId, documentId, fileName, page, chunkIndex, content, vectorScore, fusedScore, rerank);
    }
}
