package com.kanban.boards.dto;

import com.kanban.boards.entity.TaskColor;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;

import java.util.Arrays;

/**
 * Diseño del Hito 3, §4: sin versión, queda lo último que llega.
 *
 * @param color nombre exacto de la paleta ({@code "GREEN"}), o null = sin color. Llega como texto para que un número
 *              no se tome por la posición del color en la lista.
 */
public record UpdateTaskColorRequest(String color) {
    /** @throws KanbanException 400 {@code VALIDATION_ERROR} si no es de la paleta */
    public TaskColor parsed() {
        if (color == null) return null;
        return Arrays.stream(TaskColor.values()).filter(c -> c.name().equals(color)).findFirst()
                .orElseThrow(() -> KanbanException.badRequest(ErrorCode.VALIDATION_ERROR));
    }
}
