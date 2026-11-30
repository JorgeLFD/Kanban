package com.kanban.boards.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Crear un swimlane. {@code position} es opcional: sin ella el swimlane va al final; con ella se inserta en ese hueco
 * (0 = el primero) y los de debajo se desplazan uno. Un valor mayor que el total se limita al final.
 */
public record CreateSwimlaneRequest(
        @NotBlank(message = "El nombre del swimlane es obligatorio")
        @Size(max = 255, message = "El nombre del swimlane no puede superar 255 caracteres")
        String name,
        @Min(value = 0, message = "La posicion no puede ser negativa")
        Integer position
) { }
