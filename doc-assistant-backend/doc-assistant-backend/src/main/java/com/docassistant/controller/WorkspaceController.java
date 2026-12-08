package com.docassistant.controller;

import com.docassistant.dto.Dtos.MemberRequest;
import com.docassistant.dto.Dtos.MemberResponse;
import com.docassistant.dto.Dtos.WorkspaceRequest;
import com.docassistant.dto.Dtos.WorkspaceResponse;
import com.docassistant.service.WorkspaceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/workspaces")
public class WorkspaceController {

    private final WorkspaceService workspaces;

    public WorkspaceController(WorkspaceService workspaces) {
        this.workspaces = workspaces;
    }

    @GetMapping
    public List<WorkspaceResponse> list(@AuthenticationPrincipal UUID userId) {
        return workspaces.list(userId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WorkspaceResponse create(@AuthenticationPrincipal UUID userId, @Valid @RequestBody WorkspaceRequest request) {
        return workspaces.create(userId, request.name());
    }

    @DeleteMapping("/{workspaceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId) {
        workspaces.delete(userId, workspaceId);
    }

    @GetMapping("/{workspaceId}/members")
    public List<MemberResponse> members(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId) {
        return workspaces.listMembers(userId, workspaceId);
    }

    @PostMapping("/{workspaceId}/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addMember(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                          @Valid @RequestBody MemberRequest request) {
        workspaces.addMember(userId, workspaceId, request.email(), request.role());
    }

    @DeleteMapping("/{workspaceId}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@AuthenticationPrincipal UUID userId, @PathVariable UUID workspaceId,
                             @PathVariable UUID memberId) {
        workspaces.removeMember(userId, workspaceId, memberId);
    }
}
