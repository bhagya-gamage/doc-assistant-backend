package com.docassistant.ingestion;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class IngestionJobRepository {

    public record ClaimedJob(UUID id, UUID documentId, int attempts) {}

    private final JdbcTemplate jdbc;

    public IngestionJobRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void enqueue(UUID documentId) {
        jdbc.update("INSERT INTO ingestion_jobs (document_id) VALUES (?)", documentId);
    }

    public Optional<ClaimedJob> claimNext(String workerId) {
        List<ClaimedJob> claimed = jdbc.query("""
                UPDATE ingestion_jobs
                SET state = 'RUNNING', locked_by = ?, locked_at = now(), updated_at = now(), attempts = attempts + 1
                WHERE id = (
                    SELECT id FROM ingestion_jobs
                    WHERE state = 'PENDING' AND run_after <= now()
                    ORDER BY created_at
                    FOR UPDATE SKIP LOCKED
                    LIMIT 1)
                RETURNING id, document_id, attempts
                """,
                (rs, i) -> new ClaimedJob(
                        rs.getObject("id", UUID.class),
                        rs.getObject("document_id", UUID.class),
                        rs.getInt("attempts")),
                workerId);
        return claimed.stream().findFirst();
    }

    public void markDone(UUID jobId) {
        jdbc.update("UPDATE ingestion_jobs SET state = 'DONE', locked_by = NULL, updated_at = now() WHERE id = ?", jobId);
    }

    public void markFailed(UUID jobId, String error) {
        jdbc.update("""
                UPDATE ingestion_jobs SET state = 'FAILED', last_error = ?, locked_by = NULL, updated_at = now()
                WHERE id = ?
                """, error, jobId);
    }

    public void retryLater(UUID jobId, String error, int delaySeconds) {
        jdbc.update("""
                UPDATE ingestion_jobs
                SET state = 'PENDING', last_error = ?, locked_by = NULL,
                    run_after = now() + (? * interval '1 second'), updated_at = now()
                WHERE id = ?
                """, error, delaySeconds, jobId);
    }

    public int requeueStale(int staleMinutes, int maxAttempts) {
        return jdbc.update("""
                UPDATE ingestion_jobs
                SET state = CASE WHEN attempts >= ? THEN 'FAILED' ELSE 'PENDING' END,
                    last_error = 'Worker timed out', locked_by = NULL, updated_at = now()
                WHERE state = 'RUNNING' AND locked_at < now() - (? * interval '1 minute')
                """, maxAttempts, staleMinutes);
    }

    public int failOrphanedDocuments() {
        return jdbc.update("""
                UPDATE documents d
                SET status = 'FAILED', error_message = 'Ingestion timed out'
                FROM ingestion_jobs j
                WHERE j.document_id = d.id AND j.state = 'FAILED' AND d.status NOT IN ('READY', 'FAILED')
                """);
    }
}
