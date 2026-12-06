package com.docassistant.repository;

import com.docassistant.dto.Dtos.WorkspaceResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class WorkspaceRepository {

    private final JdbcTemplate jdbc;

    public WorkspaceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID create(String name, UUID ownerId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO workspaces (id, name, owner_id, created_at) VALUES (?, ?, ?, now())",
                id, name, ownerId);
        return id;
    }

    public void delete(UUID workspaceId) {
        jdbc.update("DELETE FROM workspaces WHERE id = ?", workspaceId);
    }

    public List<WorkspaceResponse> listForUser(UUID userId) {
        return jdbc.query("""
                SELECT w.id, w.name, m.role, w.created_at
                FROM workspaces w
                JOIN workspace_members m ON m.workspace_id = w.id
                WHERE m.user_id = ?
                ORDER BY w.created_at
                """,
                (rs, i) -> new WorkspaceResponse(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getString("role"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()),
                userId);
    }
}
