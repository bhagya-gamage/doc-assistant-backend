package com.docassistant.repository;

import com.docassistant.dto.Dtos.MemberResponse;
import com.docassistant.entity.WorkspaceRole;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class WorkspaceMemberRepository {

    private final JdbcTemplate jdbc;

    public WorkspaceMemberRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<WorkspaceRole> findRole(UUID workspaceId, UUID userId) {
        List<String> roles = jdbc.query(
                "SELECT role FROM workspace_members WHERE workspace_id = ? AND user_id = ?",
                (rs, i) -> rs.getString("role"), workspaceId, userId);
        return roles.stream().findFirst().map(WorkspaceRole::valueOf);
    }

    public void upsert(UUID workspaceId, UUID userId, WorkspaceRole role) {
        jdbc.update("""
                INSERT INTO workspace_members (workspace_id, user_id, role, created_at)
                VALUES (?, ?, ?, now())
                ON CONFLICT (workspace_id, user_id) DO UPDATE SET role = EXCLUDED.role
                """, workspaceId, userId, role.name());
    }

    public int remove(UUID workspaceId, UUID userId) {
        return jdbc.update("DELETE FROM workspace_members WHERE workspace_id = ? AND user_id = ?",
                workspaceId, userId);
    }

    public List<MemberResponse> list(UUID workspaceId) {
        return jdbc.query("""
                SELECT u.id, u.email, u.display_name, m.role, m.created_at
                FROM workspace_members m
                JOIN app_users u ON u.id = m.user_id
                WHERE m.workspace_id = ?
                ORDER BY m.created_at
                """,
                (rs, i) -> new MemberResponse(
                        rs.getObject("id", UUID.class),
                        rs.getString("email"),
                        rs.getString("display_name"),
                        rs.getString("role"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()),
                workspaceId);
    }
}
