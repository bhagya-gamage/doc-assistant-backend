package com.docassistant.ingestion;

import com.docassistant.config.AppProperties;
import com.docassistant.ingestion.IngestionModels.Chunk;
import com.docassistant.ingestion.IngestionModels.PageText;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class TextChunker {

    private static final int MIN_CHUNK_CHARS = 20;
    private static final String[] BREAKS = {"\n\n", ". ", "\n", " "};

    private final int chunkSize;
    private final int overlap;

    @Autowired
    public TextChunker(AppProperties props) {
        this(props.rag().chunkSize(), props.rag().chunkOverlap());
    }

    public TextChunker(int chunkSize, int overlap) {
        this.chunkSize = chunkSize;
        this.overlap = Math.min(overlap, chunkSize / 2);
    }

    /** Splits each page into overlapping chunks, preferring paragraph/sentence boundaries. */
    public List<Chunk> chunk(List<PageText> pages) {
        List<Chunk> out = new ArrayList<>();
        int index = 0;
        for (PageText page : pages) {
            String text = page.text();
            int start = 0;
            while (start < text.length()) {
                int end = Math.min(start + chunkSize, text.length());
                if (end < text.length()) {
                    end = findBreak(text, start, end);
                }
                String piece = text.substring(start, end).strip();
                if (piece.length() >= MIN_CHUNK_CHARS) {
                    out.add(new Chunk(index++, page.page(), piece));
                }
                if (end >= text.length()) break;
                start = Math.max(end - overlap, start + 1);
            }
        }
        return out;
    }

    private int findBreak(String text, int start, int end) {
        int minEnd = start + (end - start) / 2; // never cut a chunk shorter than half size
        for (String sep : BREAKS) {
            int i = text.lastIndexOf(sep, end - sep.length());
            if (i >= minEnd) {
                return i + sep.length();
            }
        }
        return end;
    }
}
