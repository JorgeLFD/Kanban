package com.kanban.boards.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** Rev18 §6.3. Solo se editan codigo y titulo de tareas activas; {@code expectedVersion} es su {@code titleVersion} (Hito 3 §3). */
public record UpdateTaskRequest(
        @NotNull(message = "La version esperada es obligatoria")
        @PositiveOrZero(message = "La version esperada no puede ser negativa")
        Long expectedVersion,
        @NotBlank(message = "El codigo es obligatorio") String code,
        @NotBlank(message = "El titulo es obligatorio") String title
) { }
