package com.kanban.boards.realtime;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Punto de entrada de los servicios para los avisos de tablero (Rev18 §11.3).
 *
 * <p>Solo registra el aviso en la transacción en curso; lo envía {@link BoardEventRelay} cuando la transacción
 * confirma. Está separado del envío para que los servicios no dependan del broker WebSocket (el broker depende a su
 * vez del control de suscripciones, que usa los servicios de acceso).
 */
@Component
public class BoardEventPublisher {
    private final ApplicationEventPublisher events;

    public BoardEventPublisher(ApplicationEventPublisher events) {
        this.events = events;
    }

    /** Registra el aviso para enviarlo tras el commit. Debe llamarse dentro de una transacción de escritura. */
    public void publish(BoardEvent event) {
        events.publishEvent(event);
    }

    /** Registra el corte del tiempo real de un usuario en un tablero, para hacerlo tras el commit (diseño 2b §5.2). */
    public void revokeAccess(BoardAccessRevoked revoked) {
        events.publishEvent(revoked);
    }
}
