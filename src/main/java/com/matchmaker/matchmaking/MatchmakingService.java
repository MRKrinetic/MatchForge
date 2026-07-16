package com.matchmaker.matchmaking;

import com.matchmaker.player.Player;
import com.matchmaker.util.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Core matchmaking service — the brain of the engine.
 *
 * Contains three operations that mirror the Go implementation exactly:
 *
 *  1. {@link #canMatch(Player, Player)}          — determines if two players can be paired
 *  2. {@link #formMatch(Player, Player)}         — creates the match, persists it, publishes to Pub/Sub
 *  3. {@link #removeFromQueue(Player, Player)}   — removes matched players from the Redis ZSet
 */
@Service
public class MatchmakingService {

    private static final Logger log = LoggerFactory.getLogger(MatchmakingService.class);

    // Redis channel consumed by MatchEventListener → WebSocket notification
    private static final String PUBSUB_CHANNEL = "matchmaking:events";

    private final RedisTemplate<String, String> redis;
    private final JsonUtil jsonUtil;

    @Value("${matchmaking.mmr-base-gap:100}")
    private double mmrBaseGap;

    @Value("${matchmaking.mmr-gap-per-30s:10}")
    private double mmrGapPer30s;

    @Value("${matchmaking.ping-limit:100}")
    private int pingLimit;

    public MatchmakingService(RedisTemplate<String, String> redis, JsonUtil jsonUtil) {
        this.redis = redis;
        this.jsonUtil = jsonUtil;
    }

    // ── 1. CanMatch ───────────────────────────────────────────────────────────

    /**
     * Determines whether two players are compatible for a match.
     *
     * Rules (from Go reference):
     *  - Same region
     *  - MMR gap ≤ base gap + (waitTimeSecs / 30) * gapPer30s   [expanding window]
     *  - Both pings ≤ pingLimit
     *
     * @param p1 first candidate
     * @param p2 second candidate
     * @return true if the players can be matched
     */
    public boolean canMatch(Player p1, Player p2) {
        // Rule 1 — region must match
        if (!p1.getRegion().equalsIgnoreCase(p2.getRegion())) {
            log.debug("[CanMatch] ⛔ Region mismatch: {} vs {}", p1.getRegion(), p2.getRegion());
            return false;
        }

        // Rule 2 — MMR gap with expanding tolerance based on wait time
        double mmrGap = Math.abs(p1.getMmr() - p2.getMmr());
        long waitTimeSecs = Instant.now().getEpochSecond() - p1.getJoinedAt();
        double maxGap = mmrBaseGap + (waitTimeSecs / 30.0) * mmrGapPer30s;

        if (mmrGap > maxGap) {
            log.debug("[CanMatch] ⛔ MMR gap too high ({} > {}) between {} and {}",
                    mmrGap, maxGap, p1.getPlayerId(), p2.getPlayerId());
            return false;
        }

        // Rule 3 — ping check
        if (p1.getPing() > pingLimit || p2.getPing() > pingLimit) {
            log.debug("[CanMatch] ⛔ Ping too high: {} ({}ms) | {} ({}ms)",
                    p1.getPlayerId(), p1.getPing(), p2.getPlayerId(), p2.getPing());
            return false;
        }

        log.info("[CanMatch] ✅ {} vs {} | MMR Gap: {} | Region: {} | Pings: {}ms / {}ms",
                p1.getPlayerId(), p2.getPlayerId(), (int) mmrGap,
                p1.getRegion(), p1.getPing(), p2.getPing());
        return true;
    }

    // ── 2. FormMatch ──────────────────────────────────────────────────────────

    /**
     * Creates a match record, persists it to Redis, and publishes the event to
     * the "matchmaking:events" Pub/Sub channel so the Notification Service can
     * push a WebSocket message to both players.
     *
     * Note: The Go reference accidentally publishes twice (duplicate Publish call).
     * This implementation publishes exactly once.
     *
     * @param p1 first matched player
     * @param p2 second matched player
     */
    public void formMatch(Player p1, Player p2) {
        String matchId = UUID.randomUUID().toString();
        Match match = new Match(matchId, List.of(p1, p2), p1.getRegion());

        String matchJson = jsonUtil.toJson(match).orElse(null);
        if (matchJson == null) {
            log.error("[FormMatch] ❌ Failed to serialise match for players {} and {}", p1.getPlayerId(), p2.getPlayerId());
            return;
        }

        // Persist full match data: GET match:{id} to retrieve later
        redis.opsForValue().set("match:" + matchId, matchJson);

        // Track which players belong to this match (used by MatchEventListener to target WS sends)
        redis.opsForSet().add("match_players:" + matchId, p1.getPlayerId(), p2.getPlayerId());

        // Publish to Redis Pub/Sub — MatchEventListener picks this up and notifies players
        redis.convertAndSend(PUBSUB_CHANNEL, matchJson);

        log.info("[FormMatch] 📣 Match published | ID: {} | Players: [{}, {}] | Region: {}",
                matchId, p1.getPlayerId(), p2.getPlayerId(), p1.getRegion());
    }

    // ── 3. RemoveFromQueue ────────────────────────────────────────────────────

    /**
     * Removes both matched players from the Redis Sorted Set queue.
     * Also deletes the individual player KV entries stored by the Kafka consumer.
     *
     * @param p1 first matched player
     * @param p2 second matched player
     */
    public void removeFromQueue(Player p1, Player p2) {
        String queueKey = "queue:%s:%s".formatted(p1.getGameMode(), p1.getRegion());

        String p1Json = jsonUtil.toJson(p1).orElse(null);
        String p2Json = jsonUtil.toJson(p2).orElse(null);

        if (p1Json == null || p2Json == null) {
            log.error("[RemoveFromQueue] ❌ Serialisation failed — players may remain in queue");
            return;
        }

        Long removed = redis.opsForZSet().remove(queueKey, p1Json, p2Json);

        // Delete player KV entries
        redis.delete(p1.getPlayerId());
        redis.delete(p2.getPlayerId());

        log.info("[RemoveFromQueue] 🗑️  {} player(s) removed from queue '{}'", removed, queueKey);
    }
}
