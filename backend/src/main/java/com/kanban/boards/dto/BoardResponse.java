package com.kanban.boards.dto;

import com.kanban.boards.entity.Board;
import java.time.Instant;
import java.util.UUID;

public record BoardResponse(
        UUID id,
        String name,
        String description,
        UUID ownerId,
        String ownerDisplayName,
        Instant createdAt,
        Instant updatedAt,
        Instant archivedAt,
        long version,
        long memberCount,
        String accessType,
        boolean readOnly
) {
    public static BoardResponse from(Board board, long memberCount, boolean readOnly) {
        return new BoardResponse(
                board.getId(), board.getName(), board.getDescription(), board.getOwnerId(),
                board.getOwner() == null ? null : board.getOwner().getDisplayName(),
                board.getCreatedAt(), board.getUpdatedAt(), board.getArchivedAt(), board.getVersion(),
                memberCount, "OWNER", readOnly);
    }
}