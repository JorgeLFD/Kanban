package com.kanban.auth.dto;

import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;

import java.time.Instant;
import java.util.UUID;

/**
 * DTO de respuesta que representa al usuario autenticado.
 *
 * Se usa en GET /api/auth/me, en la respuesta del login exitoso y en las de «Mi cuenta»
 * (PUT /api/users/me y PUT /api/users/me/preferences).
 *
 * IMPORTANTE: no incluye passwordHash. Los DTOs de respuesta nunca
 * deben exponer el hash de la contrasena ni ningun dato sensible.
 * Tampoco el correo: «Mi cuenta» no lo muestra (especificacion P1).
 *
 * Usamos record de Java: inmutable, con equals/hashCode/toString generados.
 */
public record UserResponse(
        UUID id,
        String username,
        String displayName,
        UserRole role,
        boolean active,
        Instant createdAt,
        Preferences preferences
) {
    /** Opciones de la interfaz guardadas con el usuario, para que le sigan en cualquier dispositivo. */
    public record Preferences(boolean showMoveArrows) { }

    /**
     * Factory method para construir el DTO desde la entidad.
     * Centraliza la conversion en un solo lugar.
     */
    public static UserResponse from(AppUser user) {
        return new UserResponse(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getRole(),
                user.isActive(),
                user.getCreatedAt(),
                new Preferences(user.isShowMoveArrows())
        );
    }
}
