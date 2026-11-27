package com.kanban.boards.repository;

import java.util.UUID;

/** Número de miembros de un tablero, para la lista de tableros. */
public interface BoardMemberCountProjection {
    UUID getBoardId();
    long getMemberCount();
}
