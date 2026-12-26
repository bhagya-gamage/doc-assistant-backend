package com.docassistant.retrieval;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RetrievalFusionTest {

    private static Candidate cand(UUID id) {
        return new Candidate(id, UUID.randomUUID(), "f.pdf", 1, 0, "text", 0.5, 0.0, null);
    }

    @Test
    void chunkRankedHighInBothListsWins() {
        Candidate a = cand(UUID.randomUUID());
        Candidate b = cand(UUID.randomUUID());
        Candidate c = cand(UUID.randomUUID());

        List<Candidate> fused = RetrievalService.fuse(List.of(List.of(a, b, c), List.of(c, a)), 60, 10);

        assertEquals(3, fused.size());
        assertEquals(a.chunkId(), fused.get(0).chunkId()); // 1/61 + 1/62
        assertEquals(c.chunkId(), fused.get(1).chunkId()); // 1/63 + 1/61
        assertEquals(b.chunkId(), fused.get(2).chunkId()); // 1/62 only
    }

    @Test
    void duplicatesAreMergedAndLimitIsApplied() {
        Candidate a = cand(UUID.randomUUID());
        Candidate b = cand(UUID.randomUUID());
        List<Candidate> fused = RetrievalService.fuse(List.of(List.of(a, b), List.of(a, b)), 60, 1);
        assertEquals(1, fused.size());
        assertEquals(a.chunkId(), fused.get(0).chunkId());
    }

    @Test
    void singleListKeepsItsOrder() {
        Candidate a = cand(UUID.randomUUID());
        Candidate b = cand(UUID.randomUUID());
        List<Candidate> fused = RetrievalService.fuse(List.of(List.of(a, b)), 60, 10);
        assertEquals(a.chunkId(), fused.get(0).chunkId());
        assertEquals(b.chunkId(), fused.get(1).chunkId());
    }
}
