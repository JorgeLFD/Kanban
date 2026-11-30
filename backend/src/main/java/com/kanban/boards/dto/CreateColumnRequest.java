package com.kanban.boards.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Crear una columna. {@code position} es opcional: sin ella la columna va al final; con ella se inserta en ese hueco
 * (0 = la primera) y las de la derecha se desplazan una. Un valor mayor que el total se limita al final.
 */
public record CreateColumnRequest(
        @NotBlank(message = "El nombre de la columna es obligatorio")
        @Size(max = 255, message = "El nombre de la columna no puede superar 255 caracteres")
        String name,
        @Min(value = 0, message = "La posicion no puede ser negativa")
        Integer position
) { }
