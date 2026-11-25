package com.kanban.boards.dto;

import com.kanban.boards.entity.ArchiveOrigin;

import java.time.Instant;
import java.util.UUID;

public record TaskResponse(UUID id, UUID boardId, UUID columnId, UUID swimlaneId,
                           String code, String title, Long position, boolean archived,
                           Instant archivedAt, ArchiveOrigin archiveOrigin,
                           Instant createdAt, Instant updatedAt, long version) {
}