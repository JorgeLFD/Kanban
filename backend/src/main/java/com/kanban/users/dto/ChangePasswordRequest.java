package com.kanban.users.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO para que el propio usuario cambie su contrasena.
 *
 * Requiere la contrasena actual para confirmar la identidad,
 * evitando que una sesion robada pueda cambiar la contrasena
 * sin conocer la anterior.
 */
public record ChangePasswordRequest(

        @NotBlank(message = "La contrasena actual es obligatoria")
        String currentPassword,

        @NotBlank(message = "La nueva contrasena es obligatoria")
        @Size(min = 8, message = "La nueva contrasena debe tener al menos 8 caracteres")
        String newPassword
) {}
