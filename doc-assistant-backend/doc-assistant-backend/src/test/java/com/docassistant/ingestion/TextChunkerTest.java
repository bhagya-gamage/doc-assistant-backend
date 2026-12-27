package com.docassistant.ingestion;

import com.docassistant.ingestion.IngestionModels.Chunk;
import com.docassistant.ingestion.IngestionModels.PageText;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextChunkerTest {

    @Test
    void splitsLongTextKeepingPageNumberAndSizeLimit() {
        TextChunker chunker = new TextChunker(200, 40);
        String text = "This is a sentence about company policies. ".repeat(30);

        List<Chunk> chunks = chunker.chunk(List.of(new PageText(3, text)));

        assertTrue(chunks.size() > 1, "long text should produce several chunks");
        for (int i = 0; i < chunks.size(); i++) {
            assertEquals(3, chunks.get(i).page());
            assertEquals(i, chunks.get(i).index());
            assertTrue(chunks.get(i).content().length() <= 200);
        }
    }

    @Test
    void shortPageProducesOneChunk() {
        TextChunker chunker = new TextChunker(1000, 100);
        List<Chunk> chunks = chunker.chunk(List.of(new PageText(1, "A short page with a little bit of text.")));
        assertEquals(1, chunks.size());
    }

    @Test
    void noPagesMeansNoChunks() {
        assertTrue(new TextChunker(1000, 100).chunk(List.of()).isEmpty());
    }

    @Test
    void indexesContinueAcrossPages() {
        TextChunker chunker = new TextChunker(1000, 100);
        List<Chunk> chunks = chunker.chunk(List.of(
                new PageText(1, "First page has enough text to be kept."),
                new PageText(2, "Second page also has enough text to be kept.")));
        assertEquals(2, chunks.size());
        assertEquals(0, chunks.get(0).index());
        assertEquals(1, chunks.get(1).index());
        assertEquals(2, chunks.get(1).page());
    }
}
