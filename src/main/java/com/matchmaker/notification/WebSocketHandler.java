package com.matchmaker.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.net.URI;

/**
 * Raw WebSocket handler — the Java equivalent of Go's HandleWebSocket + gorilla/websocket.
 *
 * Clients connect to: ws://localhost:8080/ws?player_id=<id>
 *
 * On connection:
 *  - Extracts the "player_id" query parameter from the WebSocket URI.
 *  - Registers the session with {@link WebSocketSessionManager}.
 *
 * On disconnection:
 *  - Removes the session from the manager.
 *
 * On text message (optional):
 *  - Currently a no-op. The server pushes events; clients don't need to send anything.
 *    Could be extended to handle heartbeats or cancel-queue requests.
 */
@Component
public class WebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(WebSocketHandler.class);

    private final WebSocketSessionManager sessionManager;

    public WebSocketHandler(WebSocketSessionManager sessionManager) {
        this.sessionManager = sessionManager;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String playerId = extractPlayerId(session);
        if (playerId == null || playerId.isBlank()) {
            log.warn("[WebSocket] ⚠️  Connection rejected — missing player_id query param");
            try {
                session.close(CloseStatus.POLICY_VIOLATION.withReason("player_id required"));
            } catch (Exception ignored) {}
            return;
        }

        sessionManager.add(playerId, session);
        log.info("[WebSocket] 🟢 Player '{}' connected. Total connected: {}",
                playerId, sessionManager.connectedCount());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String playerId = extractPlayerId(session);
        if (playerId != null) {
            sessionManager.remove(playerId);
        }
        log.info("[WebSocket] 🔴 Session closed. Status: {}. Total connected: {}",
                status, sessionManager.connectedCount());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // Server-push only — no client messages expected.
        // Log and ignore any incoming messages.
        log.debug("[WebSocket] 📩 Received (ignored) from session {}: {}", session.getId(), message.getPayload());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        String playerId = extractPlayerId(session);
        log.error("[WebSocket] ❌ Transport error for player '{}': {}", playerId, exception.getMessage());
        if (playerId != null) {
            sessionManager.remove(playerId);
        }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Extracts the "player_id" query parameter from the WebSocket session URI.
     * Returns null if the parameter is absent or the URI cannot be parsed.
     */
    private String extractPlayerId(WebSocketSession session) {
        URI uri = session.getUri();
        if (uri == null) return null;

        String query = uri.getQuery(); // e.g. "player_id=player-123"
        if (query == null || query.isBlank()) return null;

        for (String param : query.split("&")) {
            String[] kv = param.split("=", 2);
            if (kv.length == 2 && "player_id".equals(kv[0])) {
                return kv[1];
            }
        }
        return null;
    }
}
