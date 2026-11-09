package com.kanban.users.dto;

import com.kanban.users.entity.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * DTO para editar los datos de un usuario existente.
 *
 * Permite al administrador modificar email, nombre visible y rol.
 * El username no es editable para evitar confusiones en el historial.
 */
public record UpdateUserRequest(

        @NotBlank(message = "El correo electronico es obligatorio")
        @Email(message = "El correo electronico no es valido")
        @Size(max = 255)
        String email,

        @NotBlank(message = "El nombre visible es obligatorio")
        @Size(max = 100, message = "El nombre visible no puede superar los 100 caracteres")
        String displayName,

        @NotNull(message = "El rol es obligatorio")
        UserRole role
) {}
