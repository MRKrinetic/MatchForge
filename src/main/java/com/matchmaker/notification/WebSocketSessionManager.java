package com.matchmaker.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory registry of active WebSocket sessions, keyed by player ID.
 *
 * Thread safety: All operations use a {@link ConcurrentHashMap} which is safe
 * for concurrent reads and writes without additional synchronisation — matching
 * the Go reference implementation's sync.RWMutex + map pattern.
 *
 * Equivalent Go type: clients.Manager
 */
@Component
public class WebSocketSessionManager {

    private static final Logger log = LoggerFactory.getLogger(WebSocketSessionManager.class);

    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();

    /**
     * Registers a WebSocket session for the given player ID.
     * If the player already has an open session it will be replaced.
     */
    public void add(String playerId, WebSocketSession session) {
        sessions.put(playerId, session);
        log.info("[SessionManager] 🟢 Player connected: {} (session: {})", playerId, session.getId());
    }

    /**
     * Retrieves the active session for a player, or null if not connected.
     */
    public WebSocketSession get(String playerId) {
        return sessions.get(playerId);
    }

    /**
     * Removes the session for a player (called on disconnect).
     */
    public void remove(String playerId) {
        sessions.remove(playerId);
        log.info("[SessionManager] 🔴 Player disconnected: {}", playerId);
    }

    /**
     * Returns a read-only view of all currently connected players.
     * Useful for debugging or broadcasting to all players.
     */
    public Map<String, WebSocketSession> getAllSessions() {
        return Collections.unmodifiableMap(sessions);
    }

    /** Returns the number of currently connected players. */
    public int connectedCount() {
        return sessions.size();
    }
}
