package com.kanban.boards.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.kanban.boards.entity.Task;

import java.util.List;

/**
 * Una tarea con su descripción (diseño del Hito 3, §2.5): la lectura de una tarea y las escrituras de sus datos. Los
 * campos de {@link TaskResponse} van al mismo nivel que {@code description}.
 *
 * @param description HTML ya limpio por el servidor, o null sin descripción
 */
public record TaskDetailResponse(@JsonUnwrapped TaskResponse task, String description) {
    public static TaskDetailResponse from(Task t, long commentCount, List<AssigneeResponse> assignees) {
        return new TaskDetailResponse(TaskResponse.from(t, commentCount, assignees), t.getDescription());
    }
}
