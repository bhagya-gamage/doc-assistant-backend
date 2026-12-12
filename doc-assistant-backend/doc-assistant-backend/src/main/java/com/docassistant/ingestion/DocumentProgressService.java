package com.docassistant.ingestion;

import com.docassistant.dto.Dtos.DocumentResponse;
import com.docassistant.entity.DocumentStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class DocumentProgressService {

    private final JdbcTemplate jdbc;
    private final ProgressBroadcaster broadcaster;

    public DocumentProgressService(JdbcTemplate jdbc, ProgressBroadcaster broadcaster) {
        this.jdbc = jdbc;
        this.broadcaster = broadcaster;
    }

    public void update(UUID documentId, DocumentStatus status, int progress, String message) {
        jdbc.update("UPDATE documents SET status = ?, progress = ?, error_message = ? WHERE id = ?",
                status.name(), progress, message, documentId);
        publish(documentId);
    }

    public void markReady(UUID documentId, int pageCount, int chunkCount) {
        jdbc.update("""
                UPDATE documents
                SET status = 'READY', progress = 100, page_count = ?, chunk_count = ?, error_message = NULL
                WHERE id = ?
                """, pageCount, chunkCount, documentId);
        publish(documentId);
    }

    private void publish(UUID documentId) {
        List<DocumentResponse> rows = jdbc.query("""
                SELECT id, workspace_id, file_name, size_bytes, page_count, chunk_count,
                       status, progress, error_message, created_at
                FROM documents WHERE id = ?
                """,
                (rs, i) -> new DocumentResponse(
                        rs.getObject("id", UUID.class),
                        rs.getObject("workspace_id", UUID.class),
                        rs.getString("file_name"),
                        rs.getLong("size_bytes"),
                        rs.getObject("page_count", Integer.class),
                        rs.getObject("chunk_count", Integer.class),
                        rs.getString("status"),
                        rs.getInt("progress"),
                        rs.getString("error_message"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()),
                documentId);
        if (!rows.isEmpty()) {
            DocumentResponse d = rows.get(0);
            broadcaster.publish(d.workspaceId(), d);
        }
    }
}
