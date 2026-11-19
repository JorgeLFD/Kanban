package com.kanban.boards.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateBoardRequest(
        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 255, message = "El nombre no puede superar 255 caracteres")
        String name,
        @Size(max = 5000, message = "La descripcion no puede superar 5000 caracteres")
        String description
) { }