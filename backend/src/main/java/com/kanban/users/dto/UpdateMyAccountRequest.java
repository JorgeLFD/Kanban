package com.kanban.users.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO para que el propio usuario cambie su nombre visible desde «Mi cuenta» (PUT /api/users/me).
 *
 * Solo lleva el nombre: el usuario sale siempre de la sesion, y cualquier otro campo (id, username, role, email)
 * se ignora como campo desconocido. Mismas reglas que al editar desde la administracion.
 */
public record UpdateMyAccountRequest(

        @NotBlank(message = "El nombre visible es obligatorio")
        @Size(max = 100, message = "El nombre visible no puede superar los 100 caracteres")
        String displayName
) {}
