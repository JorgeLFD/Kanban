package com.kanban.boards.service;

/**
 * Qué hace {@link BoardChildAccessService#lockForMembership} con un tablero archivado (diseño 2b §4.9, PO-3).
 */
public enum ArchivedBoard {
    /** 409 {@code BOARD_ARCHIVED}: añadir, cambiar permisos y retirar. */
    REJECT,
    /** Se permite: salir. Pasar la propiedad también llega aquí, pero comprueba antes que quien llama es el propietario. */
    ALLOW
}
