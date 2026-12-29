package com.docassistant.workspace;

import com.docassistant.entity.WorkspaceRole;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkspaceRoleTest {

    @Test
    void rolesAreOrdered() {
        assertTrue(WorkspaceRole.OWNER.atLeast(WorkspaceRole.EDITOR));
        assertTrue(WorkspaceRole.EDITOR.atLeast(WorkspaceRole.VIEWER));
        assertTrue(WorkspaceRole.VIEWER.atLeast(WorkspaceRole.VIEWER));
        assertFalse(WorkspaceRole.VIEWER.atLeast(WorkspaceRole.EDITOR));
        assertFalse(WorkspaceRole.EDITOR.atLeast(WorkspaceRole.OWNER));
    }
}
