package com.docassistant.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CitationParsingTest {

    @Test
    void collectsUniqueSortedValidCitations() {
        String answer = "Interns get 14 days [2]. See also [1][2] and [9].";
        assertEquals(List.of(1, 2), RagService.citedIndexes(answer, 3));
    }

    @Test
    void ignoresAnswersWithoutCitations() {
        assertTrue(RagService.citedIndexes("No citations here.", 5).isEmpty());
    }
}
