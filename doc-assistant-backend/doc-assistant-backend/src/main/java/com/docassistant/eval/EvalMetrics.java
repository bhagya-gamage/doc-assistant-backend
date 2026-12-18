package com.docassistant.eval;

import com.docassistant.retrieval.Candidate;

import java.util.List;
import java.util.UUID;

public final class EvalMetrics {

    private EvalMetrics() {}

    public static int firstHitRank(List<Candidate> retrieved, UUID expectedDocumentId, Integer expectedPage) {
        for (int i = 0; i < retrieved.size(); i++) {
            Candidate c = retrieved.get(i);
            boolean docMatches = c.documentId().equals(expectedDocumentId);
            boolean pageMatches = expectedPage == null || c.page() == expectedPage;
            if (docMatches && pageMatches) {
                return i + 1;
            }
        }
        return 0;
    }
}
