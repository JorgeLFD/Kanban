package com.kanban.boards.realtime;

import com.kanban.boards.service.BoardChildAccessService;
import com.kanban.shared.exception.KanbanException;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.Principal;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Autoriza las suscripciones (Rev18 §11.3, Rev3.4 §15.4): solo {@code /topic/boards/{id}} y solo si el usuario puede
 * leer ese tablero, con la misma regla que REST ({@link BoardChildAccessService#authorizeRead}). Un USER no miembro
 * se rechaza aunque conozca el UUID. Cada suscripción se apunta en {@link BoardSessionRegistry} para poder cortarla
 * si el usuario deja de ser miembro (diseño 2b §5.2). Los mensajes SEND del cliente se rechazan siempre: el WebSocket es solo de
 * lectura y nunca se convierte en una operación de escritura.
 */
@Component
public class BoardSubscriptionInterceptor implements ChannelInterceptor {
    private static final Pattern BOARD_TOPIC = Pattern.compile("^/topic/boards/([0-9a-fA-F-]{36})$");

    private final BoardChildAccessService access;
    private final BoardSessionRegistry sessions;
    private final TransactionTemplate readOnlyTx;

    public BoardSubscriptionInterceptor(BoardChildAccessService access, BoardSessionRegistry sessions,
                                        TransactionTemplate tx) {
        this.access = access;
        this.sessions = sessions;
        this.readOnlyTx = new TransactionTemplate(tx.getTransactionManager());
        this.readOnlyTx.setReadOnly(true);
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor stomp = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (stomp == null || stomp.getCommand() == null) return message;
        if (stomp.getCommand() == StompCommand.SEND) throw denied("El canal es de solo lectura");
        if (stomp.getCommand() == StompCommand.UNSUBSCRIBE) {
            sessions.forgetSubscription(stomp.getSessionId(), stomp.getSubscriptionId());
            return message;
        }
        if (stomp.getCommand() == StompCommand.DISCONNECT) {
            sessions.forgetSession(stomp.getSessionId());
            return message;
        }
        if (stomp.getCommand() != StompCommand.SUBSCRIBE) return message;

        Matcher topic = BOARD_TOPIC.matcher(String.valueOf(stomp.getDestination()));
        if (!topic.matches()) throw denied("Destino no permitido");
        UserDetails user = userDetails(stomp.getUser());
        UUID boardId = UUID.fromString(topic.group(1));
        // Se apunta antes de autorizar (diseño 2b §5.2): si la autorización ve datos anteriores a una retirada, el
        // apunte ya existe cuando el corte se ejecuta tras el commit; si llega después, la autorización la rechaza.
        sessions.recordSubscription(stomp.getSessionId(), stomp.getSubscriptionId(), user.getUsername(), boardId);
        try {
            readOnlyTx.executeWithoutResult(status -> access.authorizeRead(boardId, user));
        } catch (KanbanException ex) {
            sessions.forgetSubscription(stomp.getSessionId(), stomp.getSubscriptionId());
            throw denied("Sin acceso al tablero");
        }
        return message;
    }

    private static UserDetails userDetails(Principal principal) {
        if (principal instanceof Authentication auth && auth.getPrincipal() instanceof UserDetails details) {
            return details;
        }
        throw denied("Sesion no autenticada");
    }

    private static MessageDeliveryException denied(String reason) {
        return new MessageDeliveryException(reason);
    }
}
