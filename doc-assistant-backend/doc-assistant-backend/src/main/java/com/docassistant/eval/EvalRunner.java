package com.docassistant.eval;

import com.docassistant.ai.LlmClient;
import com.docassistant.dto.Dtos.EvalCaseResponse;
import com.docassistant.eval.JudgeService.Judgement;
import com.docassistant.rag.PromptBuilder;
import com.docassistant.retrieval.Candidate;
import com.docassistant.retrieval.RetrievalService;
import com.docassistant.retrieval.RetrievalService.Config;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class EvalRunner {

    private static final Logger log = LoggerFactory.getLogger(EvalRunner.class);

    private final RetrievalService retrieval;
    private final PromptBuilder prompts;
    private final LlmClient llm;
    private final JudgeService judge;
    private final EvalStore store;
    private final ObjectMapper mapper;

    public EvalRunner(RetrievalService retrieval, PromptBuilder prompts, LlmClient llm, JudgeService judge,
                      EvalStore store, ObjectMapper mapper) {
        this.retrieval = retrieval;
        this.prompts = prompts;
        this.llm = llm;
        this.judge = judge;
        this.store = store;
        this.mapper = mapper;
    }

    public void run(UUID runId, UUID userId, UUID workspaceId, List<EvalCaseResponse> cases,
                    List<String> pipelines, int topK, boolean withJudge) {
        try {
            for (EvalCaseResponse c : cases) {
                for (String pipeline : pipelines) {
                    evaluateOne(runId, userId, workspaceId, c, pipeline, topK, withJudge);
                    store.incrementProgress(runId);
                }
            }
            store.finishRun(runId, "DONE", null);
        } catch (Exception e) {
            log.error("Eval run {} failed", runId, e);
            store.finishRun(runId, "FAILED", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }

    private void evaluateOne(UUID runId, UUID userId, UUID workspaceId, EvalCaseResponse c, String pipeline,
                             int topK, boolean withJudge) {
        long started = System.nanoTime();
        long latencyMs = 0;
        try {
            Config cfg = EvalPipelines.resolve(pipeline, topK);
            List<Candidate> hits = retrieval.retrieve(userId, workspaceId, null, c.question(), cfg);
            latencyMs = (System.nanoTime() - started) / 1_000_000;

            Double recall = null;
            Double mrr = null;
            if (c.expectedDocumentId() != null) {
                int rank = EvalMetrics.firstHitRank(hits, c.expectedDocumentId(), c.expectedPage());
                recall = rank > 0 ? 1.0 : 0.0;
                mrr = rank > 0 ? 1.0 / rank : 0.0;
            }

            String answer = null;
            Double faithfulness = null;
            Double relevance = null;
            if (withJudge) {
                if (hits.isEmpty()) {
                    answer = PromptBuilder.NO_ANSWER;
                    relevance = 0.0;
                } else {
                    answer = llm.complete(null, prompts.buildAnswerMessages(List.of(), hits, c.question()), false);
                    Judgement j = judge.judge(c.question(), answer, hits);
                    faithfulness = j.faithfulness();
                    relevance = j.relevance();
                }
            }
            store.insertResult(runId, c.id(), pipeline, c.question(), recall, mrr, faithfulness, relevance,
                    latencyMs, retrievedJson(hits), answer);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Eval run interrupted", e);
        } catch (Exception e) {
            log.warn("Eval item failed (pipeline {}): {}", pipeline, e.getMessage());
            store.insertResult(runId, c.id(), pipeline, c.question(), null, null, null, null, latencyMs, null,
                    "ERROR: " + e.getMessage());
        }
    }

    private String retrievedJson(List<Candidate> hits) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Candidate h : hits) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("documentId", h.documentId());
            row.put("fileName", h.fileName());
            row.put("page", h.page());
            row.put("vectorScore", h.vectorScore());
            row.put("rerankScore", h.rerankScore());
            rows.add(row);
        }
        try {
            return mapper.writeValueAsString(rows);
        } catch (Exception e) {
            return null;
        }
    }
}
