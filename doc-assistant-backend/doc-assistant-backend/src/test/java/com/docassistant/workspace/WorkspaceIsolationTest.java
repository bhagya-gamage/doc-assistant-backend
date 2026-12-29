package com.docassistant.workspace;

import com.docassistant.ingestion.IngestionModels.Chunk;
import com.docassistant.retrieval.Candidate;
import com.docassistant.retrieval.VectorStoreService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class WorkspaceIsolationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    VectorStoreService vectors;

    @Test
    void searchNeverReturnsChunksFromAWorkspaceTheUserDoesNotBelongTo() {
        UUID userA = user("a-" + UUID.randomUUID() + "@test.com");
        UUID userB = user("b-" + UUID.randomUUID() + "@test.com");
        UUID wsA = workspace(userA, "Workspace A");
        UUID wsB = workspace(userB, "Workspace B");
        UUID docA = document(wsA, userA, "a.pdf");
        UUID docB = document(wsB, userB, "b.pdf");

        float[] v = new float[1536];
        Arrays.fill(v, 0.1f);
        vectors.replaceChunks(docA, wsA, List.of(new Chunk(0, 1, "refund policy for customers of company A")), List.of(v));
        vectors.replaceChunks(docB, wsB, List.of(new Chunk(0, 1, "refund policy secret of company B")), List.of(v));

        // user A sees only A's chunk in A's workspace
        List<Candidate> aInA = vectors.vectorSearch(userA, wsA, null, v, 10);
        assertEquals(1, aInA.size());
        assertTrue(aInA.get(0).content().contains("company A"));

        // nobody can read a workspace they are not a member of, by vector or by keyword
        assertTrue(vectors.vectorSearch(userA, wsB, null, v, 10).isEmpty());
        assertTrue(vectors.vectorSearch(userB, wsA, null, v, 10).isEmpty());
        assertEquals(1, vectors.keywordSearch(userA, wsA, null, "refund policy", v, 10).size());
        assertTrue(vectors.keywordSearch(userA, wsB, null, "refund policy", v, 10).isEmpty());
        assertTrue(vectors.keywordSearch(userB, wsA, null, "refund policy", v, 10).isEmpty());

        // membership is what grants access: add A to B's workspace and A can now read it
        jdbc.update("INSERT INTO workspace_members (workspace_id, user_id, role, created_at) VALUES (?, ?, 'VIEWER', now())",
                wsB, userA);
        assertEquals(1, vectors.vectorSearch(userA, wsB, null, v, 10).size());
    }

    private UUID user(String email) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app_users (id, email, password_hash, display_name, created_at) VALUES (?, ?, 'x', 'T', now())",
                id, email);
        return id;
    }

    private UUID workspace(UUID owner, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO workspaces (id, name, owner_id, created_at) VALUES (?, ?, ?, now())", id, name, owner);
        jdbc.update("INSERT INTO workspace_members (workspace_id, user_id, role, created_at) VALUES (?, ?, 'OWNER', now())",
                id, owner);
        return id;
    }

    private UUID document(UUID workspaceId, UUID userId, String fileName) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO documents (id, workspace_id, uploaded_by, file_name, storage_path, size_bytes, status, progress, created_at)
                VALUES (?, ?, ?, ?, ?, 1, 'READY', 100, now())
                """, id, workspaceId, userId, fileName, "/tmp/" + fileName);
        return id;
    }
}
