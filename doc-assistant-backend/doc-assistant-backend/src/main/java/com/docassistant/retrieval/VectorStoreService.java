package com.docassistant.retrieval;

import com.docassistant.ingestion.IngestionModels.Chunk;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class VectorStoreService {

    private static final String SCOPE = """
            c.workspace_id = :wid
            AND d.status = 'READY'
            AND EXISTS (SELECT 1 FROM workspace_members m
                        WHERE m.workspace_id = c.workspace_id AND m.user_id = :userId)
            """;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public VectorStoreService(JdbcTemplate jdbc, NamedParameterJdbcTemplate named) {
        this.jdbc = jdbc;
        this.named = named;
    }

    @Transactional
    public void replaceChunks(UUID documentId, UUID workspaceId, List<Chunk> chunks, List<float[]> embeddings) {
        if (chunks.size() != embeddings.size()) {
            throw new IllegalArgumentException("chunks and embeddings size mismatch");
        }
        jdbc.update("DELETE FROM document_chunks WHERE document_id = ?", documentId);

        List<Object[]> rows = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            Chunk c = chunks.get(i);
            rows.add(new Object[]{documentId, workspaceId, c.index(), c.page(), c.content(),
                    toVectorLiteral(embeddings.get(i))});
        }
        jdbc.batchUpdate(
                "INSERT INTO document_chunks (document_id, workspace_id, chunk_index, page_number, content, embedding) "
                        + "VALUES (?, ?, ?, ?, ?, CAST(? AS vector))",
                rows);
    }

    /** Top-k by cosine similarity. */
    public List<Candidate> vectorSearch(UUID userId, UUID workspaceId, List<UUID> documentIds,
                                        float[] queryVector, int k) {
        StringBuilder sql = new StringBuilder("""
                SELECT c.id, c.document_id, d.file_name, c.page_number, c.chunk_index, c.content,
                       1 - (c.embedding <=> CAST(:q AS vector)) AS vscore
                FROM document_chunks c
                JOIN documents d ON d.id = c.document_id
                WHERE\s""").append(SCOPE);
        MapSqlParameterSource params = baseParams(userId, workspaceId, queryVector, k);
        appendDocumentFilter(sql, params, documentIds);
        sql.append(" ORDER BY c.embedding <=> CAST(:q AS vector) LIMIT :k");
        return named.query(sql.toString(), params, (rs, n) -> map(rs));
    }

    /**
     * Keyword search with Postgres full-text ranking (ts_rank_cd, close to BM25 but not identical).
     * Question terms are OR-ed together so a natural-language question still matches.
     * The cosine score is computed too, so every candidate carries a comparable vectorScore.
     */
    public List<Candidate> keywordSearch(UUID userId, UUID workspaceId, List<UUID> documentIds,
                                         String text, float[] queryVector, int k) {
        StringBuilder sql = new StringBuilder("""
                WITH qq AS (
                    SELECT to_tsquery('english', replace(CAST(plainto_tsquery('english', :text) AS text), '&', '|')) AS tsq
                )
                SELECT c.id, c.document_id, d.file_name, c.page_number, c.chunk_index, c.content,
                       1 - (c.embedding <=> CAST(:q AS vector)) AS vscore
                FROM document_chunks c
                JOIN documents d ON d.id = c.document_id, qq
                WHERE c.tsv @@ qq.tsq AND\s""").append(SCOPE);
        MapSqlParameterSource params = baseParams(userId, workspaceId, queryVector, k).addValue("text", text);
        appendDocumentFilter(sql, params, documentIds);
        sql.append(" ORDER BY ts_rank_cd(c.tsv, qq.tsq) DESC LIMIT :k");
        return named.query(sql.toString(), params, (rs, n) -> map(rs));
    }

    public void deleteByDocument(UUID documentId) {
        jdbc.update("DELETE FROM document_chunks WHERE document_id = ?", documentId);
    }

    private static MapSqlParameterSource baseParams(UUID userId, UUID workspaceId, float[] q, int k) {
        return new MapSqlParameterSource()
                .addValue("q", toVectorLiteral(q))
                .addValue("userId", userId)
                .addValue("wid", workspaceId)
                .addValue("k", k);
    }

    private static void appendDocumentFilter(StringBuilder sql, MapSqlParameterSource params, List<UUID> documentIds) {
        if (documentIds != null && !documentIds.isEmpty()) {
            sql.append(" AND d.id IN (:docIds)");
            params.addValue("docIds", documentIds);
        }
    }

    private static Candidate map(ResultSet rs) throws SQLException {
        return new Candidate(
                rs.getObject("id", UUID.class),
                rs.getObject("document_id", UUID.class),
                rs.getString("file_name"),
                rs.getInt("page_number"),
                rs.getInt("chunk_index"),
                rs.getString("content"),
                rs.getDouble("vscore"),
                0.0,
                null);
    }

    static String toVectorLiteral(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }
}
