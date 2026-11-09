package com.kanban.users.dto;

import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;

import java.time.Instant;
import java.util.UUID;

/**
 * DTO de respuesta para los endpoints de administracion de usuarios.
 *
 * Incluye email y updatedAt ademas de los campos basicos.
 * Indica tambien si el usuario tiene una invitacion pendiente
 * (sin mostrar el token ni su hash).
 *
 * NUNCA incluye passwordHash ni invitationTokenHash.
 */
public record UserAdminResponse(
        UUID id,
        String username,
        String email,
        String displayName,
        UserRole role,
        boolean active,
        boolean invitationPending,
        Instant createdAt,
        Instant updatedAt
) {
    public static UserAdminResponse from(AppUser user) {
        return new UserAdminResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getDisplayName(),
                user.getRole(),
                user.isActive(),
                user.getInvitationTokenHash() != null,
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}
