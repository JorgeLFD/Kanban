package com.kanban.boards.dto;

import com.kanban.boards.entity.BoardColumn;
import com.kanban.boards.entity.WipMode;
import java.time.Instant;
import java.util.UUID;

public record ColumnResponse(UUID id, UUID boardId, String name, long position,
                             Integer wipLimit, WipMode wipMode, Instant archivedAt,
                             long version, long activeTaskCount, boolean wipExceeded,
                             boolean readOnly, String warning, long totalTaskCount) {
    public static ColumnResponse from(BoardColumn c, long count, boolean readOnly, String warning, long totalTaskCount) {
        return new ColumnResponse(c.getId(), c.getBoardId(), c.getName(), c.getPosition(),
                c.getWipLimit(), c.getWipMode(), c.getArchivedAt(), c.getVersion(), count,
                c.getWipLimit() != null && count > c.getWipLimit(), readOnly, warning, totalTaskCount);
    }
}