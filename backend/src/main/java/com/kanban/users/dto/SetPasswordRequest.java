package com.kanban.users.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO para establecer la contrasena inicial mediante token de invitacion.
 *
 * El usuario recibe el token por un canal seguro (el administrador se lo
 * comunica manualmente en esta fase) y lo utiliza junto con su nueva
 * contrasena para activar su cuenta.
 *
 * El token es de un solo uso y tiene caducidad.
 */
public record SetPasswordRequest(

        @NotBlank(message = "El nombre de usuario es obligatorio")
        String username,

        @NotBlank(message = "El token de invitacion es obligatorio")
        String token,

        @NotBlank(message = "La nueva contrasena es obligatoria")
        @Size(min = 8, message = "La contrasena debe tener al menos 8 caracteres")
        String newPassword
) {}
