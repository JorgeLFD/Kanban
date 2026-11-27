package com.kanban.boards.realtime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

/**
 * STOMP sobre WebSocket en {@code /ws} con el broker simple en memoria (Rev3.4 §15.1; sin brokers externos, §18).
 *
 * <p>Seguridad:
 * <ul>
 *   <li>Handshake: {@code /ws} exige sesión autenticada (SecurityConfig); la cookie de sesión la envía el navegador.
 *       Solo se acepta desde el propio origen o desde los de {@code kanban.websocket.allowed-origins}, para que otra
 *       web no pueda abrir el WebSocket con la sesión del usuario. En producción, frontend y backend comparten
 *       origen y la lista queda vacía; en desarrollo incluye el servidor de Angular.</li>
 *   <li>Suscripción: {@link BoardSubscriptionInterceptor} solo deja suscribirse a {@code /topic/boards/{id}} a quien
 *       puede leer ese tablero (miembro o ADMIN).</li>
 *   <li>Corte: {@link BoardSessionRegistry} cierra con 4403 la conexión de quien deja de ser miembro (diseño 2b
 *       §5.2).</li>
 *   <li>Los clientes no pueden enviar mensajes: no hay prefijo de aplicación y el interceptor rechaza SEND.</li>
 * </ul>
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private final BoardSubscriptionInterceptor subscriptions;
    private final BoardSessionRegistry sessions;
    private final String[] allowedOrigins;

    public WebSocketConfig(BoardSubscriptionInterceptor subscriptions, BoardSessionRegistry sessions,
                           @Value("${kanban.websocket.allowed-origins:}") String[] allowedOrigins) {
        this.subscriptions = subscriptions;
        this.sessions = sessions;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOrigins(allowedOrigins);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.addDecoratorFactory(sessions);
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(subscriptions);
    }
}
