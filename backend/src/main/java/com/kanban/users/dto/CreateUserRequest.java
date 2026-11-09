package com.kanban.users.dto;

import com.kanban.users.entity.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * DTO para la creacion de un nuevo usuario por el administrador.
 *
 * El administrador proporciona username, email, nombre visible y rol.
 * La contrasena NO se establece aqui: el usuario recibirá un token de
 * invitacion para establecerla el mismo en el primer acceso.
 */
public record CreateUserRequest(

        @NotBlank(message = "El nombre de usuario es obligatorio")
        @Size(min = 3, max = 50, message = "El nombre de usuario debe tener entre 3 y 50 caracteres")
        String username,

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
