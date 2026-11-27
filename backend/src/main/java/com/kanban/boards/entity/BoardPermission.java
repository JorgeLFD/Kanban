package com.kanban.boards.entity;

/**
 * Los 12 permisos de un miembro de tablero (especificación 2b §4, diseño 2b §2.1).
 * El orden es el del catálogo y es el que se usa al serializar listas de permisos.
 */
public enum BoardPermission {
    TASK_EDIT,
    TASK_MOVE,
    TASK_ARCHIVE,
    TASK_DELETE,
    COLUMN_MANAGE,
    COLUMN_DELETE,
    SWIMLANE_MANAGE,
    SWIMLANE_DELETE,
    BOARD_EDIT,
    BOARD_ARCHIVE,
    MEMBERS_MANAGE,
    PERMISSIONS_MANAGE
}
