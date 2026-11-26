package com.kanban.boards.dto;

import com.kanban.boards.entity.ArchiveOrigin;
import com.kanban.boards.entity.Task;

import java.time.Instant;
import java.util.UUID;

public record TaskResponse(UUID id, UUID boardId, UUID columnId, UUID swimlaneId,
                           String code, String title, Long position, boolean archived,
                           Instant archivedAt, ArchiveOrigin archiveOrigin,
                           Instant createdAt, Instant updatedAt, long version) {
    public static TaskResponse from(Task t) {
        return new TaskResponse(t.getId(), t.getBoardId(), t.getColumnId(), t.getSwimlaneId(),
                t.getCode(), t.getTitle(), t.getArchivedAt() == null ? t.getPosition() : null,
                t.getArchivedAt() != null, t.getArchivedAt(), t.getArchiveOrigin(),
                t.getCreatedAt(), t.getUpdatedAt(), t.getVersion());
    }
}
