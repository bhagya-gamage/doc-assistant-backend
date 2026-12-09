package com.docassistant.ingestion;

import java.util.List;

public final class IngestionModels {

    private IngestionModels() {}

    public record PageText(int page, String text) {}

    public record PdfContent(int pageCount, List<PageText> pages) {}

    public record Chunk(int index, int page, String content) {}
}
