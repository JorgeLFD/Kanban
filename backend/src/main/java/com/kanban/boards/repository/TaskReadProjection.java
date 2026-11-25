package com.kanban.boards.repository;

import java.time.Instant;
import java.util.UUID;

public interface TaskReadProjection {
    UUID getId();
    UUID getBoardId();
    UUID getColumnId();
    UUID getSwimlaneId();
    String getCode();
    String getTitle();
    Long getPosition();
    Instant getArchivedAt();
    String getArchiveOrigin();
    Instant getCreatedAt();
    Instant getUpdatedAt();
    long getVersion();
}