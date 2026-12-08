package com.docassistant.service;

import com.docassistant.dto.Dtos.MemberResponse;
import com.docassistant.dto.Dtos.WorkspaceResponse;
import com.docassistant.entity.StoredDocument;
import com.docassistant.entity.UserAccount;
import com.docassistant.entity.WorkspaceRole;
import com.docassistant.repository.StoredDocumentRepository;
import com.docassistant.repository.UserRepository;
import com.docassistant.repository.WorkspaceMemberRepository;
import com.docassistant.repository.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class WorkspaceService {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceService.class);

    private final WorkspaceRepository workspaces;
    private final WorkspaceMemberRepository members;
    private final UserRepository users;
    private final StoredDocumentRepository documents;
    private final WorkspaceAccessService access;

    public WorkspaceService(WorkspaceRepository workspaces, WorkspaceMemberRepository members, UserRepository users,
                            StoredDocumentRepository documents, WorkspaceAccessService access) {
        this.workspaces = workspaces;
        this.members = members;
        this.users = users;
        this.documents = documents;
        this.access = access;
    }

    @Transactional
    public WorkspaceResponse create(UUID userId, String name) {
        UUID id = workspaces.create(name.strip(), userId);
        members.upsert(id, userId, WorkspaceRole.OWNER);
        return new WorkspaceResponse(id, name.strip(), WorkspaceRole.OWNER.name(), Instant.now());
    }

    public List<WorkspaceResponse> list(UUID userId) {
        return workspaces.listForUser(userId);
    }

    public List<MemberResponse> listMembers(UUID userId, UUID workspaceId) {
        access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        return members.list(workspaceId);
    }

    @Transactional
    public void addMember(UUID userId, UUID workspaceId, String email, WorkspaceRole role) {
        access.require(userId, workspaceId, WorkspaceRole.OWNER);
        if (role == WorkspaceRole.OWNER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A workspace has exactly one owner");
        }
        UserAccount target = users.findByEmailIgnoreCase(email.strip())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No user with that email"));
        if (members.findRole(workspaceId, target.getId()).filter(r -> r == WorkspaceRole.OWNER).isPresent()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That user already owns this workspace");
        }
        members.upsert(workspaceId, target.getId(), role);
    }

    /** The owner can remove anyone; any other member can remove themselves (leave). */
    @Transactional
    public void removeMember(UUID userId, UUID workspaceId, UUID targetUserId) {
        WorkspaceRole role = access.require(userId, workspaceId, WorkspaceRole.VIEWER);
        boolean leaving = userId.equals(targetUserId);
        if (!leaving && role != WorkspaceRole.OWNER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the owner can remove other members");
        }
        WorkspaceRole targetRole = members.findRole(workspaceId, targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Member not found"));
        if (targetRole == WorkspaceRole.OWNER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The owner cannot be removed; delete the workspace instead");
        }
        members.remove(workspaceId, targetUserId);
    }

    @Transactional
    public void delete(UUID userId, UUID workspaceId) {
        access.require(userId, workspaceId, WorkspaceRole.OWNER);
        List<StoredDocument> docs = documents.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId);
        workspaces.delete(workspaceId); // documents, chunks, chats, eval data cascade
        for (StoredDocument d : docs) {
            try {
                Files.deleteIfExists(Path.of(d.getStoragePath()));
            } catch (IOException e) {
                log.warn("Could not delete file {}", d.getStoragePath(), e);
            }
        }
    }
}
