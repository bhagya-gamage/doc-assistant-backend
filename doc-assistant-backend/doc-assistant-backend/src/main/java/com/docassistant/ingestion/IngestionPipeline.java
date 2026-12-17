package com.docassistant.ingestion;

import com.docassistant.ai.EmbeddingClient;
import com.docassistant.entity.DocumentStatus;
import com.docassistant.entity.StoredDocument;
import com.docassistant.ingestion.IngestionModels.Chunk;
import com.docassistant.ingestion.IngestionModels.PdfContent;
import com.docassistant.repository.StoredDocumentRepository;
import com.docassistant.retrieval.VectorStoreService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

@Service
public class IngestionPipeline {

    private static final Logger log = LoggerFactory.getLogger(IngestionPipeline.class);

    private final StoredDocumentRepository documents;
    private final PdfTextExtractor extractor;
    private final TextChunker chunker;
    private final EmbeddingClient embeddings;
    private final VectorStoreService vectors;
    private final DocumentProgressService progress;

    public IngestionPipeline(StoredDocumentRepository documents, PdfTextExtractor extractor, TextChunker chunker,
                             EmbeddingClient embeddings, VectorStoreService vectors,
                             DocumentProgressService progress) {
        this.documents = documents;
        this.extractor = extractor;
        this.chunker = chunker;
        this.embeddings = embeddings;
        this.vectors = vectors;
        this.progress = progress;
    }

    public void process(UUID documentId) throws Exception {
        StoredDocument doc = documents.findById(documentId).orElse(null);
        if (doc == null) return; // deleted while queued

        progress.update(documentId, DocumentStatus.PARSING, 5, null);
        PdfContent pdf = extractor.extract(Path.of(doc.getStoragePath()));

        progress.update(documentId, DocumentStatus.CHUNKING, 25, null);
        List<Chunk> chunks = chunker.chunk(pdf.pages());
        if (chunks.isEmpty()) {
            throw new PermanentIngestionException("No extractable text found (scanned PDF? OCR is not supported yet)");
        }

        progress.update(documentId, DocumentStatus.EMBEDDING, 30, null);
        int total = chunks.size();
        List<float[]> vectorsOut = embeddings.embed(
                chunks.stream().map(Chunk::content).toList(),
                done -> progress.update(documentId, DocumentStatus.EMBEDDING, 30 + (int) (65.0 * done / total), null));

        vectors.replaceChunks(documentId, doc.getWorkspaceId(), chunks, vectorsOut);
        progress.markReady(documentId, pdf.pageCount(), total);
        log.info("Document {} ready: {} pages, {} chunks", documentId, pdf.pageCount(), total);
    }
}
