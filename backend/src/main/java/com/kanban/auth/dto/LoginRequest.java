package com.kanban.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO de entrada para el endpoint POST /api/auth/login.
 *
 * Recibe las credenciales del usuario desde el frontend.
 * Se valida con Bean Validation antes de procesarse.
 *
 * No es una entidad JPA: no se persiste directamente.
 */
public record LoginRequest(

        @NotBlank(message = "El nombre de usuario es obligatorio")
        @Size(min = 3, max = 50, message = "El nombre de usuario debe tener entre 3 y 50 caracteres")
        String username,

        @NotBlank(message = "La contrasena es obligatoria")
        String password
) {}
