package com.docassistant.controller;

import com.docassistant.dto.Dtos.EvalCaseRequest;
import com.docassistant.dto.Dtos.EvalCaseResponse;
import com.docassistant.dto.Dtos.EvalRunDetail;
import com.docassistant.dto.Dtos.EvalRunRequest;
import com.docassistant.dto.Dtos.EvalRunResponse;
import com.docassistant.eval.EvalService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/eval")
public class EvalController {

    private final EvalService eval;

    public EvalController(EvalService eval) {
        this.eval = eval;
    }

    @GetMapping("/cases")
    public List<EvalCaseResponse> cases(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId) {
        return eval.listCases(userId, workspaceId);
    }

    @PostMapping("/cases")
    @ResponseStatus(HttpStatus.CREATED)
    public EvalCaseResponse createCase(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                                       @Valid @RequestBody EvalCaseRequest request) {
        return eval.createCase(userId, workspaceId, request);
    }

    @PostMapping("/cases/from-message/{messageId}")
    @ResponseStatus(HttpStatus.CREATED)
    public EvalCaseResponse createFromMessage(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                                              @PathVariable UUID messageId) {
        return eval.createCaseFromMessage(userId, workspaceId, messageId);
    }

    @DeleteMapping("/cases/{caseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCase(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                           @PathVariable UUID caseId) {
        eval.deleteCase(userId, workspaceId, caseId);
    }

    @PostMapping("/runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EvalRunResponse startRun(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                                    @Valid @RequestBody(required = false) EvalRunRequest request) {
        return eval.startRun(userId, workspaceId,
                request == null ? new EvalRunRequest(null, null, null, null) : request);
    }

    @GetMapping("/runs")
    public List<EvalRunResponse> runs(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId) {
        return eval.listRuns(userId, workspaceId);
    }

    @GetMapping("/runs/{runId}")
    public EvalRunDetail run(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                             @PathVariable UUID runId) {
        return eval.getRun(userId, workspaceId, runId);
    }
}
