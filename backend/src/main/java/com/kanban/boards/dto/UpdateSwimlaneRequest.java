package com.kanban.boards.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateSwimlaneRequest(
        @NotBlank(message = "El nombre del swimlane es obligatorio")
        @Size(max = 255, message = "El nombre del swimlane no puede superar 255 caracteres")
        String name,
        @NotNull Long expectedVersion
) { }