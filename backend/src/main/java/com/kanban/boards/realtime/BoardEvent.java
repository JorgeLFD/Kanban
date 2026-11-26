package com.kanban.boards.realtime;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Aviso de que algo cambió en un tablero (Rev18 §11.1). Se publica en {@code /topic/boards/{boardId}} solo
 * después del commit.
 *
 * <p>Decisión de esta unidad: el aviso lleva el tipo, la entidad, su versión y un payload mínimo; los clientes
 * vuelven a leer el tablero por REST al recibirlo. Rev18 §11.2 propone además un snapshot de grupos y WIP en cada
 * evento; se deja para cuando haga falta, porque para 5–15 usuarios releer el tablero es suficiente y evita duplicar
 * en los eventos la lógica de lectura (ver PROJECT_STATUS, «Tiempo real»).
 *
 * @param entityId entidad afectada (tarea, columna, swimlane o el propio tablero)
 * @param version  versión de la entidad tras el cambio, o null si se eliminó
 * @param actor    usuario que hizo el cambio (informativo: el mismo usuario puede tener el tablero abierto en varias
 *                 pestañas, así que el cliente no lo usa para descartar avisos)
 */
public record BoardEvent(BoardEventType type, UUID boardId, UUID entityId, Long version, Instant occurredAt,
                         String actor, Map<String, Object> payload) {

    public static BoardEvent of(BoardEventType type, UUID boardId, UUID entityId, Long version, String actor) {
        return new BoardEvent(type, boardId, entityId, version, Instant.now(), actor, Map.of());
    }

    public static BoardEvent of(BoardEventType type, UUID boardId, UUID entityId, Long version, String actor,
                                Map<String, Object> payload) {
        return new BoardEvent(type, boardId, entityId, version, Instant.now(), actor, payload);
    }

    /** Destino STOMP del tablero. */
    public String destination() {
        return destinationFor(boardId);
    }

    public static String destinationFor(UUID boardId) {
        return "/topic/boards/" + boardId;
    }
}
