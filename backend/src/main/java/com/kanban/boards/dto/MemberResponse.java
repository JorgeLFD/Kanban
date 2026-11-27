package com.kanban.boards.dto;

import com.kanban.boards.entity.BoardMember;
import com.kanban.boards.entity.BoardPermission;
import com.kanban.boards.entity.BoardProfile;
import com.kanban.users.entity.AppUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Miembro de un tablero (diseño 2b §4). Nunca lleva el correo.
 *
 * @param profile {@code OWNER} para el propietario; si no, el perfil que coincide con sus permisos o {@code CUSTOM}
 *                (PO-1)
 * @param version versión de su fila, para cambiar sus permisos o retirarlo
 */
public record MemberResponse(
        UUID userId,
        String username,
        String displayName,
        boolean active,
        boolean owner,
        List<BoardPermission> permissions,
        String profile,
        long version,
        Instant joinedAt
) {
    public static MemberResponse from(BoardMember member, UUID ownerId) {
        AppUser user = member.getUser();
        boolean owner = user.getId().equals(ownerId);
        var permissions = member.permissions();
        return new MemberResponse(user.getId(), user.getUsername(), user.getDisplayName(), user.isActive(), owner,
                permissions.stream().sorted().toList(), owner ? "OWNER" : BoardProfile.nameFor(permissions),
                member.getVersion(), member.getJoinedAt());
    }
}
