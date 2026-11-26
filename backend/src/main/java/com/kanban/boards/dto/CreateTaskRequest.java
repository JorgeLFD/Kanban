package com.kanban.boards.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** Rev18 §6.2. No tiene {@code position}: la tarea se añade siempre al final de su grupo. */
public record CreateTaskRequest(
        @NotNull(message = "La columna es obligatoria") UUID columnId,
        UUID swimlaneId,
        @NotBlank(message = "El codigo es obligatorio") String code,
        @NotBlank(message = "El titulo es obligatorio") String title
) { }
