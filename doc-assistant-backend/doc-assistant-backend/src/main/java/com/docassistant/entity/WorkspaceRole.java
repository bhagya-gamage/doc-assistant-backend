package com.docassistant.entity;

public enum WorkspaceRole {
    VIEWER,
    EDITOR,
    OWNER;

    public boolean atLeast(WorkspaceRole other) {
        return this.ordinal() >= other.ordinal();
    }
}
