package com.kanban.users.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO para editar los datos de un usuario existente.
 *
 * Permite al administrador modificar email y nombre visible.
 * El username no es editable para evitar confusiones en el historial.
 * El rol tampoco: se elige al crear la cuenta y no cambia nunca (ADR-004).
 * Si un cliente antiguo envia "role", se ignora como cualquier campo desconocido.
 */
public record UpdateUserRequest(

        @NotBlank(message = "El correo electronico es obligatorio")
        @Email(message = "El correo electronico no es valido")
        @Size(max = 255)
        String email,

        @NotBlank(message = "El nombre visible es obligatorio")
        @Size(max = 100, message = "El nombre visible no puede superar los 100 caracteres")
        String displayName
) {}
