package com.kanban.boards.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.UUID;

/**
 * Rev18 §6.4. {@code position} es el indice cero-based en el grupo destino despues de retirar la tarea
 * de su grupo de origen; un valor mayor que el tamano del grupo se limita al final.
 */
public record MoveTaskRequest(
        @NotNull(message = "La version esperada es obligatoria")
        @PositiveOrZero(message = "La version esperada no puede ser negativa")
        Long expectedVersion,
        @NotNull(message = "La columna es obligatoria") UUID columnId,
        UUID swimlaneId,
        @NotNull(message = "La posicion es obligatoria")
        @PositiveOrZero(message = "La posicion no puede ser negativa")
        Integer position
) { }
