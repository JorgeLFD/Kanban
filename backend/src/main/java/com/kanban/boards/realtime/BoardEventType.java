package com.kanban.boards.realtime;

/** Tipos de aviso de la especificación §10.1 y Rev18 §11.1. Son estables: el frontend los usa por nombre. */
public enum BoardEventType {
    BOARD_UPDATED,
    BOARD_ARCHIVED,
    BOARD_RESTORED,

    COLUMN_CREATED,
    COLUMN_UPDATED,
    COLUMN_REORDERED,
    COLUMN_WIP_CHANGED,
    COLUMN_ARCHIVED,
    COLUMN_RESTORED,
    COLUMN_DELETED,

    SWIMLANE_CREATED,
    SWIMLANE_UPDATED,
    SWIMLANE_REORDERED,
    SWIMLANE_DELETED,

    TASK_CREATED,
    TASK_UPDATED,
    TASK_MOVED,
    TASK_REORDERED,
    TASK_ARCHIVED,
    TASK_RESTORED,
    TASK_DELETED
}
