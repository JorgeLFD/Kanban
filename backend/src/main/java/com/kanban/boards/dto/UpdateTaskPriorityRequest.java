package com.kanban.boards.dto;

import com.kanban.boards.entity.TaskPriority;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;

import java.util.Arrays;

/**
 * Diseño del Hito 3, §4: sin versión, queda lo último que llega.
 *
 * @param priority nombre exacto ({@code "HIGH"}); obligatoria. Llega como texto, como el color, para que un número no
 *                 se tome por la posición en la lista.
 */
public record UpdateTaskPriorityRequest(String priority) {
    /** @throws KanbanException 400 {@code VALIDATION_ERROR} si falta o no existe */
    public TaskPriority parsed() {
        return Arrays.stream(TaskPriority.values()).filter(p -> p.name().equals(priority)).findFirst()
                .orElseThrow(() -> KanbanException.badRequest(ErrorCode.VALIDATION_ERROR));
    }
}
