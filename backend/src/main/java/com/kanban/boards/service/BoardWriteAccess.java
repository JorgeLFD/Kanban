package com.kanban.boards.service;

import com.kanban.boards.entity.Board;
import com.kanban.boards.entity.BoardMember;
import com.kanban.users.entity.AppUser;

/**
 * Resultado de {@link BoardChildAccessService#lockForMembership}: el tablero ya bloqueado, quien llama y su fila de
 * miembro, leídos después del lock.
 */
public record BoardWriteAccess(Board board, AppUser user, BoardMember member) {
    public boolean isOwner() {
        return board.getOwnerId().equals(user.getId());
    }
}
