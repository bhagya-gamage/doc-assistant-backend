package com.docassistant.service;

import com.docassistant.entity.WorkspaceRole;
import com.docassistant.repository.WorkspaceMemberRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class WorkspaceAccessService {

    private final WorkspaceMemberRepository members;

    public WorkspaceAccessService(WorkspaceMemberRepository members) {
        this.members = members;
    }


    public WorkspaceRole require(UUID userId, UUID workspaceId, WorkspaceRole minimum) {
        WorkspaceRole role = members.findRole(workspaceId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workspace not found"));
        if (!role.atLeast(minimum)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You need the " + minimum + " role for this action");
        }
        return role;
    }
}
