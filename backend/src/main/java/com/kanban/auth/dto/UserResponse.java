package com.kanban.auth.dto;

import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;

import java.time.Instant;
import java.util.UUID;

/**
 * DTO de respuesta que representa al usuario autenticado.
 *
 * Se usa en GET /api/auth/me y en la respuesta del login exitoso.
 *
 * IMPORTANTE: no incluye passwordHash. Los DTOs de respuesta nunca
 * deben exponer el hash de la contrasena ni ningun dato sensible.
 *
 * Usamos record de Java: inmutable, con equals/hashCode/toString generados.
 */
public record UserResponse(
        UUID id,
        String username,
        String displayName,
        UserRole role,
        boolean active,
        Instant createdAt
) {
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
                user.getCreatedAt()
        );
    }
}
