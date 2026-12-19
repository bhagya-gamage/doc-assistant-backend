package com.docassistant.eval;

import com.docassistant.dto.Dtos.EvalCaseResponse;
import com.docassistant.dto.Dtos.EvalResultResponse;
import com.docassistant.dto.Dtos.EvalRunResponse;
import com.docassistant.dto.Dtos.PipelineSummary;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class EvalStore {

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public EvalStore(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public UUID createCase(UUID workspaceId, String question, String expectedAnswer,
                           UUID expectedDocumentId, Integer expectedPage, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO eval_cases (id, workspace_id, question, expected_answer, expected_document_id,
                                        expected_page, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, now())
                """, id, workspaceId, question, expectedAnswer, expectedDocumentId, expectedPage, createdBy);
        return id;
    }

    public List<EvalCaseResponse> listCases(UUID workspaceId) {
        return jdbc.query("""
                SELECT id, question, expected_answer, expected_document_id, expected_page, created_at
                FROM eval_cases WHERE workspace_id = ? ORDER BY created_at
                """, caseMapper(), workspaceId);
    }

    public Optional<EvalCaseResponse> findCase(UUID workspaceId, UUID caseId) {
        return jdbc.query("""
                SELECT id, question, expected_answer, expected_document_id, expected_page, created_at
                FROM eval_cases WHERE workspace_id = ? AND id = ?
                """, caseMapper(), workspaceId, caseId).stream().findFirst();
    }

    public boolean deleteCase(UUID workspaceId, UUID caseId) {
        return jdbc.update("DELETE FROM eval_cases WHERE workspace_id = ? AND id = ?", workspaceId, caseId) > 0;
    }

    public UUID createRun(UUID workspaceId, String name, List<String> pipelines, int topK, boolean judge,
                          int totalItems, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO eval_runs (id, workspace_id, name, pipelines, top_k, judge, status, total_items,
                                       completed_items, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, 'RUNNING', ?, 0, ?, now())
                """, id, workspaceId, name, String.join(",", pipelines), topK, judge, totalItems, createdBy);
        return id;
    }

    public void incrementProgress(UUID runId) {
        jdbc.update("UPDATE eval_runs SET completed_items = completed_items + 1 WHERE id = ?", runId);
    }

    public void finishRun(UUID runId, String status, String error) {
        jdbc.update("UPDATE eval_runs SET status = ?, error_message = ?, finished_at = now() WHERE id = ?",
                status, error, runId);
    }

    public List<EvalRunResponse> listRuns(UUID workspaceId) {
        return jdbc.query(RUN_SELECT + " WHERE workspace_id = ? ORDER BY created_at DESC", runMapper(), workspaceId);
    }

    public Optional<EvalRunResponse> findRun(UUID workspaceId, UUID runId) {
        return jdbc.query(RUN_SELECT + " WHERE workspace_id = ? AND id = ?", runMapper(), workspaceId, runId)
                .stream().findFirst();
    }

    private static final String RUN_SELECT = """
            SELECT id, name, pipelines, top_k, judge, status, total_items, completed_items,
                   error_message, created_at, finished_at
            FROM eval_runs""";

    public void insertResult(UUID runId, UUID caseId, String pipeline, String question, Double recall, Double mrr,
                             Double faithfulness, Double relevance, long latencyMs, String retrievedJson,
                             String answer) {
        jdbc.update("""
                INSERT INTO eval_results (run_id, case_id, pipeline, question, recall, mrr, faithfulness,
                                          relevance, latency_ms, retrieved_json, answer)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, runId, caseId, pipeline, question, recall, mrr, faithfulness, relevance, latencyMs,
                retrievedJson, answer);
    }

    public List<PipelineSummary> summary(UUID runId) {
        return jdbc.query("""
                SELECT pipeline,
                       COUNT(*) AS n,
                       AVG(recall) AS recall,
                       AVG(mrr) AS mrr,
                       AVG(faithfulness) AS faithfulness,
                       AVG(relevance) AS relevance,
                       CAST(AVG(latency_ms) AS double precision) AS latency
                FROM eval_results WHERE run_id = ?
                GROUP BY pipeline ORDER BY pipeline
                """,
                (rs, i) -> new PipelineSummary(
                        rs.getString("pipeline"),
                        rs.getInt("n"),
                        rs.getObject("recall", Double.class),
                        rs.getObject("mrr", Double.class),
                        rs.getObject("faithfulness", Double.class),
                        rs.getObject("relevance", Double.class),
                        rs.getObject("latency", Double.class)),
                runId);
    }

    public List<EvalResultResponse> results(UUID runId) {
        return jdbc.query("""
                SELECT case_id, pipeline, question, recall, mrr, faithfulness, relevance, latency_ms,
                       retrieved_json, answer
                FROM eval_results WHERE run_id = ? ORDER BY created_at
                """,
                (rs, i) -> new EvalResultResponse(
                        rs.getObject("case_id", UUID.class),
                        rs.getString("pipeline"),
                        rs.getString("question"),
                        rs.getObject("recall", Double.class),
                        rs.getObject("mrr", Double.class),
                        rs.getObject("faithfulness", Double.class),
                        rs.getObject("relevance", Double.class),
                        rs.getLong("latency_ms"),
                        parseJson(rs.getString("retrieved_json")),
                        rs.getString("answer")),
                runId);
    }

    private static RowMapper<EvalCaseResponse> caseMapper() {
        return (rs, i) -> new EvalCaseResponse(
                rs.getObject("id", UUID.class),
                rs.getString("question"),
                rs.getString("expected_answer"),
                rs.getObject("expected_document_id", UUID.class),
                rs.getObject("expected_page", Integer.class),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }

    private static RowMapper<EvalRunResponse> runMapper() {
        return (rs, i) -> new EvalRunResponse(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                Arrays.asList(rs.getString("pipelines").split(",")),
                rs.getInt("top_k"),
                rs.getBoolean("judge"),
                rs.getString("status"),
                rs.getInt("total_items"),
                rs.getInt("completed_items"),
                rs.getString("error_message"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                instant(rs.getObject("finished_at", OffsetDateTime.class)));
    }

    private static Instant instant(OffsetDateTime t) {
        return t == null ? null : t.toInstant();
    }

    private JsonNode parseJson(String json) {
        if (json == null) return null;
        try {
            return mapper.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }
}
