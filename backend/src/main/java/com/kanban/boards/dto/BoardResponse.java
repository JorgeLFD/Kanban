package com.kanban.boards.dto;

import com.kanban.boards.entity.Board;
import com.kanban.boards.entity.BoardPermission;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Tablero desde el punto de vista de quien lo pide (diseño 2b §6.1).
 *
 * @param accessType  {@code OWNER}, {@code READER}, {@code BASIC}, {@code COLLABORATOR}, {@code CUSTOM} o
 *                    {@code ADMIN} (administrador de la plataforma, que consulta sin ser miembro)
 * @param permissions permisos guardados de quien pide, en el orden del catálogo; vacío para el ADMIN
 * @param readOnly    {@code true} solo para el administrador de la plataforma
 */
public record BoardResponse(
        UUID id,
        String name,
        String description,
        UUID ownerId,
        String ownerDisplayName,
        Instant createdAt,
        Instant updatedAt,
        Instant archivedAt,
        long version,
        long memberCount,
        String accessType,
        List<BoardPermission> permissions,
        boolean readOnly
) {
    public static BoardResponse from(Board board, long memberCount, String accessType,
                                     Set<BoardPermission> permissions, boolean readOnly) {
        return new BoardResponse(
                board.getId(), board.getName(), board.getDescription(), board.getOwnerId(),
                board.getOwner() == null ? null : board.getOwner().getDisplayName(),
                board.getCreatedAt(), board.getUpdatedAt(), board.getArchivedAt(), board.getVersion(),
                memberCount, accessType, permissions.stream().sorted().toList(), readOnly);
    }
}
