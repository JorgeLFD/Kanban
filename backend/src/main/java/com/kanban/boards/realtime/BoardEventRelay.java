package com.kanban.boards.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envía por WebSocket los avisos registrados con {@link BoardEventPublisher}, solo cuando la transacción confirma.
 * Si hay rollback no se envía nada. Un fallo al enviar no afecta a la operación, que ya está confirmada: los clientes
 * se resincronizan al reconectar (Rev3.4 §15.5).
 */
@Component
class BoardEventRelay {
    private static final Logger log = LoggerFactory.getLogger(BoardEventRelay.class);

    private final SimpMessagingTemplate broker;

    BoardEventRelay(SimpMessagingTemplate broker) {
        this.broker = broker;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void afterCommit(BoardEvent event) {
        try {
            broker.convertAndSend(event.destination(), event);
        } catch (RuntimeException ex) {
            log.warn("No se pudo enviar el aviso {} del tablero {}", event.type(), event.boardId(), ex);
        }
    }
}
