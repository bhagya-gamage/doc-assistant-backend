package com.docassistant.eval;

import com.docassistant.config.AppProperties;
import com.docassistant.dto.Dtos.EvalCaseRequest;
import com.docassistant.dto.Dtos.EvalCaseResponse;
import com.docassistant.dto.Dtos.EvalRunDetail;
import com.docassistant.dto.Dtos.EvalRunRequest;
import com.docassistant.dto.Dtos.EvalRunResponse;
import com.docassistant.entity.WorkspaceRole;
import com.docassistant.repository.StoredDocumentRepository;
import com.docassistant.service.ChatService;
import com.docassistant.service.ChatService.LabeledExample;
import com.docassistant.service.WorkspaceAccessService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

@Service
public class EvalService {

    private final EvalStore store;
    private final EvalRunner runner;
    private final WorkspaceAccessService access;
    private final StoredDocumentRepository documents;
    private final ChatService chat;
    private final AppProperties props;
    private final Executor evalExecutor;

    public EvalService(EvalStore store, EvalRunner runner, WorkspaceAccessService access,
                       StoredDocumentRepository documents, ChatService chat, AppProperties props,
                       @Qualifier("evalExecutor") Executor evalExecutor) {
        this.store = store;
        this.runner = runner;
        this.access = access;
        this.documents = documents;
        this.chat = chat;
        this.props = props;
        this.evalExecutor = evalExecutor;
    }

    // ---------- cases ----------
    public EvalCaseResponse createCase(UUID userId, UUID workspaceId, EvalCaseRequest req) {
        access.require(userId, workspaceId, WorkspaceRole.EDITOR);
        requireDocumentInWorkspace(workspaceId, req.expectedDocumentId());
        UUID id = store.createCase(workspaceId, req.question().strip(), blankToNull(req.expectedAnswer()),
                req.expectedDocumentId(), req.expectedPage(), userId);
        return store.findCase(workspaceId, id).orElseThrow();
    }

    /** Feedback loop: a thumbs-up answer becomes a test case; its top source is the expected document/page. */
    public EvalCaseResponse createCaseFromMessage(UUID userId, UUID workspaceId, UUID messageId) {
        access.require(userId, workspaceId, WorkspaceRole.EDITOR);
        LabeledExample ex = chat.labeledExample(userId, workspaceId, messageId);
        UUID docId = ex.documentId();
        if (docId != null && documents.findByIdAndWorkspaceId(docId, workspaceId).isEmpty()) {
            docId = null; // the cited document was deleted since
        }
        UUID id = store.createCase(workspaceId, ex.question(), ex.answer(), docId,
                docId == null ? null : ex.page(), userId);
        return store.findCase(workspaceId, id).orElseThrow();
    }

    public List<EvalCaseResponse> listCases(UUID userId, UUID workspaceId) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        return store.listCases(workspaceId);
    }

    public void deleteCase(UUID userId, UUID workspaceId, UUID caseId) {
        access.require(userId, workspaceId, WorkspaceRole.EDITOR);
        if (!store.deleteCase(workspaceId, caseId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Test case not found");
        }
    }

    // ---------- runs ----------
    public EvalRunResponse startRun(UUID userId, UUID workspaceId, EvalRunRequest req) {
        access.require(userId, workspaceId, WorkspaceRole.EDITOR);

        List<String> pipelines = (req.pipelines() == null || req.pipelines().isEmpty())
                ? EvalPipelines.DEFAULT
                : req.pipelines().stream().map(p -> p.strip().toLowerCase()).distinct().toList();
        for (String p : pipelines) {
            if (!EvalPipelines.isValid(p)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Unknown pipeline '" + p + "'. Allowed: " + EvalPipelines.ALL);
            }
        }
        int topK = req.topK() == null ? props.rag().topK() : req.topK();
        boolean judge = req.judge() == null || req.judge();

        List<EvalCaseResponse> cases = store.listCases(workspaceId);
        if (cases.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add at least one test case first");
        }
        if (cases.size() > props.eval().maxCases()) {
            cases = cases.subList(0, props.eval().maxCases());
        }

        String name = (req.name() == null || req.name().isBlank()) ? "Run " + Instant.now() : req.name().strip();
        UUID runId = store.createRun(workspaceId, name, pipelines, topK, judge, cases.size() * pipelines.size(), userId);

        List<EvalCaseResponse> casesToRun = cases;
        evalExecutor.execute(() -> runner.run(runId, userId, workspaceId, casesToRun, pipelines, topK, judge));
        return store.findRun(workspaceId, runId).orElseThrow();
    }

    public List<EvalRunResponse> listRuns(UUID userId, UUID workspaceId) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        return store.listRuns(workspaceId);
    }

    public EvalRunDetail getRun(UUID userId, UUID workspaceId, UUID runId) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        EvalRunResponse run = store.findRun(workspaceId, runId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Run not found"));
        return new EvalRunDetail(run, store.summary(runId), store.results(runId));
    }

    // ---------- helpers ----------
    private void requireDocumentInWorkspace(UUID workspaceId, UUID documentId) {
        if (documentId != null && documents.findByIdAndWorkspaceId(documentId, workspaceId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "expectedDocumentId is not in this workspace");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
