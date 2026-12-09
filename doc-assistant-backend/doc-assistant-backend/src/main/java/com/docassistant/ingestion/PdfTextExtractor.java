package com.docassistant.ingestion;

import com.docassistant.ingestion.IngestionModels.PageText;
import com.docassistant.ingestion.IngestionModels.PdfContent;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Component
public class PdfTextExtractor {

    public PdfContent extract(Path file) throws IOException {
        List<PageText> pages = new ArrayList<>();
        try (PDDocument pdf = Loader.loadPDF(file.toFile())) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            int total = pdf.getNumberOfPages();
            for (int p = 1; p <= total; p++) {
                stripper.setStartPage(p);
                stripper.setEndPage(p);
                String text = normalize(stripper.getText(pdf));
                if (!text.isBlank()) {
                    pages.add(new PageText(p, text));
                }
            }
            return new PdfContent(total, pages);
        }
    }

    private static String normalize(String raw) {
        return raw
                .replace("\u0000", " ")        // Postgres rejects NUL characters
                .replace("\r\n", "\n")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }
}
