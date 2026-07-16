package com.matchmaker.notification;

import com.matchmaker.matchmaking.Match;
import com.matchmaker.util.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Set;

/**
 * Redis Pub/Sub listener — the notification bridge between the Matchmaking Service
 * and connected WebSocket clients.
 *
 * Subscribes to the "matchmaking:events" channel (wired in {@link com.matchmaker.config.RedisConfig}).
 * The method name {@code onMatchEvent} must match the delegate method name registered
 * in {@code MessageListenerAdapter}.
 *
 * Flow on receiving a match event:
 *  1. Parse the Match JSON payload.
 *  2. Look up "match_players:{matchId}" in Redis to get the two player IDs.
 *  3. For each player ID, find their active WebSocket session via {@link WebSocketSessionManager}.
 *  4. Send the match JSON to the player's WebSocket session.
 *
 * This mirrors Go's ListenForMatches function in internal/ws/pubSub.go.
 */
@Component
public class MatchEventListener implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(MatchEventListener.class);

    private final WebSocketSessionManager sessionManager;
    private final RedisTemplate<String, String> redis;
    private final JsonUtil jsonUtil;

    public MatchEventListener(WebSocketSessionManager sessionManager,
                              RedisTemplate<String, String> redis,
                              JsonUtil jsonUtil) {
        this.sessionManager = sessionManager;
        this.redis = redis;
        this.jsonUtil = jsonUtil;
    }

    /**
     * Called by the {@link org.springframework.data.redis.listener.adapter.MessageListenerAdapter}
     * when a message arrives on the "matchmaking:events" channel.
     *
     * @param payload the raw message payload (match JSON string)
     */
    public void onMatchEvent(String payload) {
        log.debug("[MatchEventListener] 📨 Received match event: {}", payload);

        // 1. Deserialise the Match object to get the match ID
        Match match = jsonUtil.fromJson(payload, Match.class).orElse(null);
        if (match == null) {
            log.error("[MatchEventListener] ❌ Failed to parse match payload");
            return;
        }

        String matchId = match.getId();

        // 2. Fetch the player IDs for this match from the Redis Set
        Set<String> playerIds = redis.opsForSet().members("match_players:" + matchId);
        if (playerIds == null || playerIds.isEmpty()) {
            log.warn("[MatchEventListener] ⚠️  No player IDs found for match {}", matchId);
            return;
        }

        // 3. Enrich the payload with a human-readable message
        String enrichedPayload = addNotificationMessage(payload, matchId);

        // 4. Push to each matched player's WebSocket session
        for (String playerId : playerIds) {
            WebSocketSession session = sessionManager.get(playerId);
            if (session == null || !session.isOpen()) {
                log.warn("[MatchEventListener] ⚠️  No active WebSocket for player {}", playerId);
                continue;
            }

            try {
                session.sendMessage(new TextMessage(enrichedPayload));
                log.info("[MatchEventListener] 📬 Match notification sent to player {}", playerId);
            } catch (IOException e) {
                log.error("[MatchEventListener] ❌ Failed to send to player {}: {}", playerId, e.getMessage());
            }
        }
    }

    /**
     * Required by {@link MessageListener} interface — delegates to {@link #onMatchEvent(String)}.
     */
    @Override
    public void onMessage(Message message, byte[] pattern) {
        onMatchEvent(new String(message.getBody()));
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Injects a "message" and "type" field into the raw JSON payload so clients
     * receive a human-readable notification alongside the match data.
     *
     * We do a simple string manipulation to avoid a full round-trip deserialise → modify → serialise.
     */
    private String addNotificationMessage(String json, String matchId) {
        String notification = "🎯 You've been matched! Match ID: " + matchId;
        // Insert before the closing brace
        if (json.endsWith("}")) {
            return json.substring(0, json.length() - 1)
                    + ",\"type\":\"match_found\""
                    + ",\"message\":\"" + notification + "\""
                    + "}";
        }
        return json; // fallback: return unchanged if format is unexpected
    }
}
