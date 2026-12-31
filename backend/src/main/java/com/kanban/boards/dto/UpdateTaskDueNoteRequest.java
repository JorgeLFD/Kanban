package com.kanban.boards.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * Diseño del Hito 3, §4: la nota de la fecha límite, con la versión de la fecha límite que se estaba editando.
 *
 * @param note texto; se recorta, vacío o null la quitan, y como mucho 100 caracteres
 */
public record UpdateTaskDueNoteRequest(
        @NotNull(message = "La version esperada es obligatoria")
        @PositiveOrZero(message = "La version esperada no puede ser negativa")
        Long expectedVersion,
        String note
) { }
