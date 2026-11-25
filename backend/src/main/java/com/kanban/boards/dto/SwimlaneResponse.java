package com.kanban.boards.dto;

import com.kanban.boards.entity.Swimlane;
import java.util.UUID;

public record SwimlaneResponse(UUID id, UUID boardId, String name, long position, long version, boolean readOnly, long taskCount) {
    public static SwimlaneResponse from(Swimlane s, boolean readOnly, long taskCount) {
        return new SwimlaneResponse(s.getId(), s.getBoardId(), s.getName(), s.getPosition(), s.getVersion(), readOnly, taskCount);
    }
}