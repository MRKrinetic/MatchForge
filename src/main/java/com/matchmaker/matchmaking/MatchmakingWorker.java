package com.matchmaker.matchmaking;

import com.matchmaker.player.Player;
import com.matchmaker.util.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Matchmaking Worker — the scheduled engine that pairs players from the Redis ZSet.
 *
 * Runs every {@code matchmaking.worker-interval-ms} milliseconds (default: 3 s).
 * For each supported region × mode combination it:
 *
 *  1. Reads all candidate players from the Redis Sorted Set (ordered by joinedAt).
 *  2. Iterates pairs using an O(n²) inner loop (acceptable for small queues; can
 *     be optimised to ZRANGEBYSCORE for production).
 *  3. Calls {@link MatchmakingService#canMatch} for each pair.
 *  4. On a match: calls {@link MatchmakingService#formMatch} then
 *     {@link MatchmakingService#removeFromQueue}.
 *  5. Skips players already matched in this iteration.
 *
 * This is the direct Java equivalent of Go's RunMatchmaking goroutine.
 */
@Component
public class MatchmakingWorker {

    private static final Logger log = LoggerFactory.getLogger(MatchmakingWorker.class);

    private final RedisTemplate<String, String> redis;
    private final MatchmakingService matchmakingService;
    private final JsonUtil jsonUtil;

    @Value("${matchmaking.regions:asia,europe,na,sa}")
    private String regionsConfig;

    @Value("${matchmaking.modes:solo}")
    private String modesConfig;

    public MatchmakingWorker(RedisTemplate<String, String> redis,
                             MatchmakingService matchmakingService,
                             JsonUtil jsonUtil) {
        this.redis = redis;
        this.matchmakingService = matchmakingService;
        this.jsonUtil = jsonUtil;
    }

    /**
     * Main matchmaking loop — fired every {@code worker-interval-ms} milliseconds.
     *
     * fixedDelayString reads from application.yml so the interval is tunable
     * without recompilation.
     */
    @Scheduled(fixedDelayString = "${matchmaking.worker-interval-ms:3000}")
    public void runMatchmaking() {
        String[] regions = regionsConfig.split(",");
        String[] modes   = modesConfig.split(",");

        for (String mode : modes) {
            for (String region : regions) {
                processQueue(mode.trim(), region.trim());
            }
        }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private void processQueue(String mode, String region) {
        String queueKey = "queue:%s:%s".formatted(mode, region);

        // Retrieve all players currently in the queue (ordered by joinedAt score)
        Set<String> rawCandidates = redis.opsForZSet().range(queueKey, 0, -1);
        if (rawCandidates == null || rawCandidates.isEmpty()) {
            log.debug("[Worker] ℹ️  No candidates in queue '{}'", queueKey);
            return;
        }

        List<Player> candidates = parseCandidates(rawCandidates);
        log.debug("[Worker] 🔍 Checking {} candidates in queue '{}'", candidates.size(), queueKey);

        // Track which players have already been matched in this iteration
        Set<String> matchedIds = new HashSet<>();

        for (int i = 0; i < candidates.size(); i++) {
            Player p1 = candidates.get(i);
            if (matchedIds.contains(p1.getPlayerId())) continue;

            for (int j = i + 1; j < candidates.size(); j++) {
                Player p2 = candidates.get(j);
                if (matchedIds.contains(p2.getPlayerId())) continue;

                if (matchmakingService.canMatch(p1, p2)) {
                    log.info("[Worker] ✅ Match found: {} vs {} in {} ({})",
                            p1.getPlayerId(), p2.getPlayerId(), region, mode);

                    // Mark both as matched so we don't double-match them
                    matchedIds.add(p1.getPlayerId());
                    matchedIds.add(p2.getPlayerId());

                    // Publish match event + remove from queue
                    matchmakingService.formMatch(p1, p2);
                    matchmakingService.removeFromQueue(p1, p2);

                    break; // p1 is matched — move to the next unmatched player
                }
            }
        }
    }

    /**
     * Parses raw JSON strings from Redis into {@link Player} objects, skipping
     * any entries that cannot be deserialised.
     */
    private List<Player> parseCandidates(Set<String> rawSet) {
        List<Player> result = new ArrayList<>();
        for (String json : rawSet) {
            jsonUtil.fromJson(json, Player.class).ifPresent(result::add);
        }
        return result;
    }
}
