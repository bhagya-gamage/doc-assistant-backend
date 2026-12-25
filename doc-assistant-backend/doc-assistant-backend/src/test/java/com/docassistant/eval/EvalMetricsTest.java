package com.docassistant.eval;

import com.docassistant.retrieval.Candidate;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EvalMetricsTest {

    private static Candidate cand(UUID doc, int page) {
        return new Candidate(UUID.randomUUID(), doc, "f.pdf", page, 0, "text", 0.5, 0.0, null);
    }

    @Test
    void returnsRankOfFirstMatchingDocument() {
        UUID expected = UUID.randomUUID();
        List<Candidate> hits = List.of(cand(UUID.randomUUID(), 1), cand(expected, 4), cand(expected, 5));
        assertEquals(2, EvalMetrics.firstHitRank(hits, expected, null));
    }

    @Test
    void pageMustMatchWhenGiven() {
        UUID expected = UUID.randomUUID();
        List<Candidate> hits = List.of(cand(expected, 4), cand(expected, 7));
        assertEquals(2, EvalMetrics.firstHitRank(hits, expected, 7));
        assertEquals(0, EvalMetrics.firstHitRank(hits, expected, 9));
    }

    @Test
    void noMatchMeansZero() {
        assertEquals(0, EvalMetrics.firstHitRank(List.of(cand(UUID.randomUUID(), 1)), UUID.randomUUID(), null));
        assertEquals(0, EvalMetrics.firstHitRank(List.of(), UUID.randomUUID(), null));
    }
}
