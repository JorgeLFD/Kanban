package com.kanban.boards.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** Diseño del Hito 3, §5: el texto nuevo, con la versión del comentario que se estaba editando. */
public record UpdateCommentRequest(
        @NotNull(message = "La version esperada es obligatoria")
        @PositiveOrZero(message = "La version esperada no puede ser negativa")
        Long expectedVersion,
        String body
) { }
