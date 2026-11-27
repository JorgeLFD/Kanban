package com.kanban.boards.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.handler.WebSocketHandlerDecoratorFactory;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Conexiones WebSocket abiertas y a qué tablero está suscrita cada una, para cortar el tiempo real de quien deja de
 * ser miembro (diseño 2b §5.2). En memoria, como el broker.
 *
 * <ul>
 *   <li>{@link #decorate} guarda cada {@link WebSocketSession} al abrirse y la olvida al cerrarse.</li>
 *   <li>{@link BoardSubscriptionInterceptor} apunta cada suscripción <em>antes</em> de autorizarla y la borra con
 *       {@code UNSUBSCRIBE} o {@code DISCONNECT}; {@link SessionDisconnectEvent} cubre los cierres bruscos.</li>
 *   <li>Tras el commit de una retirada o una salida ({@link BoardAccessRevoked}) se cierran con el código
 *       {@value #ACCESS_REVOKED_CODE} las conexiones de ese usuario suscritas a ese tablero. Si hay rollback no se
 *       corta nada. Sus conexiones a otros tableros siguen abiertas.</li>
 * </ul>
 *
 * <p>El id de sesión STOMP ({@code simpSessionId}) es el de la {@link WebSocketSession}: Spring lo asigna así en
 * {@code StompSubProtocolHandler}. {@code BoardMembersRealtimeIntegrationTest} lo comprueba, porque si no coincidiera
 * el corte no encontraría la conexión.
 */
@Component
public class BoardSessionRegistry implements WebSocketHandlerDecoratorFactory {
    /** Código de cierre al perder el acceso a un tablero ({@code BOARD_ACCESS_REVOKED}). */
    public static final int ACCESS_REVOKED_CODE = 4403;
    public static final CloseStatus ACCESS_REVOKED = new CloseStatus(ACCESS_REVOKED_CODE, "BOARD_ACCESS_REVOKED");

    private static final Logger log = LoggerFactory.getLogger(BoardSessionRegistry.class);

    private final Map<String, WebSocketSession> connections = new ConcurrentHashMap<>();
    /** sesión → (id de suscripción → suscripción). */
    private final Map<String, Map<String, Subscription>> subscriptions = new ConcurrentHashMap<>();

    record Subscription(String username, UUID boardId) { }

    @Override
    public WebSocketHandler decorate(WebSocketHandler handler) {
        return new WebSocketHandlerDecorator(handler) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                connections.put(session.getId(), session);
                super.afterConnectionEstablished(session);
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
                forgetSession(session.getId());
                super.afterConnectionClosed(session, status);
            }
        };
    }

    void recordSubscription(String sessionId, String subscriptionId, String username, UUID boardId) {
        subscriptions.computeIfAbsent(sessionId, id -> new ConcurrentHashMap<>())
                .put(String.valueOf(subscriptionId), new Subscription(username, boardId));
    }

    void forgetSubscription(String sessionId, String subscriptionId) {
        Map<String, Subscription> subs = subscriptions.get(sessionId);
        if (subs != null) subs.remove(String.valueOf(subscriptionId));
    }

    void forgetSession(String sessionId) {
        connections.remove(sessionId);
        subscriptions.remove(sessionId);
    }

    @EventListener
    void onDisconnect(SessionDisconnectEvent event) {
        forgetSession(event.getSessionId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void afterCommit(BoardAccessRevoked revoked) {
        closeSubscribers(revoked.boardId(), revoked.username());
    }

    /** Cierra con 4403 cada conexión de {@code username} suscrita a {@code boardId}. */
    void closeSubscribers(UUID boardId, String username) {
        Subscription target = new Subscription(username, boardId);
        for (Map.Entry<String, Map<String, Subscription>> entry : Set.copyOf(subscriptions.entrySet())) {
            if (!entry.getValue().containsValue(target)) continue;
            WebSocketSession session = connections.get(entry.getKey());
            if (session == null) {
                log.warn("Suscripción de {} al tablero {} sin conexión registrada (sesión {})", username, boardId,
                        entry.getKey());
                continue;
            }
            try {
                session.close(ACCESS_REVOKED);
            } catch (IOException | RuntimeException ex) {
                log.warn("No se pudo cerrar la conexión {} de {} al tablero {}", entry.getKey(), username, boardId, ex);
            }
        }
    }

    /** Número de suscripciones apuntadas (para las pruebas). */
    int subscriptionCount() {
        return subscriptions.values().stream().mapToInt(Map::size).sum();
    }
}
