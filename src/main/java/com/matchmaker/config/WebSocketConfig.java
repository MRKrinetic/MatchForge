package com.matchmaker.config;

import com.matchmaker.notification.WebSocketHandler;
import com.matchmaker.notification.WebSocketSessionManager;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * WebSocket configuration.
 *
 * Registers the raw {@link WebSocketHandler} at the "/ws" endpoint.
 * Clients connect with a query parameter: ws://host:8080/ws?player_id=<id>
 *
 * Note: We intentionally use raw WebSocket (not STOMP) to mirror the simplicity
 * of the Go reference implementation which uses gorilla/websocket directly.
 * Allowed origins are set to "*" for local development; restrict this in production.
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final WebSocketHandler webSocketHandler;
    private final WebSocketSessionManager sessionManager;

    public WebSocketConfig(WebSocketHandler webSocketHandler,
                           WebSocketSessionManager sessionManager) {
        this.webSocketHandler = webSocketHandler;
        this.sessionManager = sessionManager;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry
                .addHandler(webSocketHandler, "/ws")
                .setAllowedOrigins("*");   // ⚠️ Restrict in production
    }
}
