package com.kanban.boards.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * Diseño del Hito 3, §4: la descripción entera, con la versión de la descripción que se estaba editando.
 *
 * @param description HTML; null o vacío la quitan
 */
public record UpdateTaskDescriptionRequest(
        @NotNull(message = "La version esperada es obligatoria")
        @PositiveOrZero(message = "La version esperada no puede ser negativa")
        Long expectedVersion,
        String description
) { }
