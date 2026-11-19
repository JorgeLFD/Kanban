package com.kanban.boards.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateColumnRequest(
        @NotBlank(message = "El nombre de la columna es obligatorio")
        @Size(max = 255, message = "El nombre de la columna no puede superar 255 caracteres")
        String name
) { }