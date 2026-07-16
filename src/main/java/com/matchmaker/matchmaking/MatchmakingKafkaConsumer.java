package com.matchmaker.matchmaking;

import com.matchmaker.player.Player;
import com.matchmaker.util.JsonUtil;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Kafka Consumer — the bridge between Kafka and the Redis matchmaking state.
 *
 * Responsibility:
 *  Consume player join events from the "player-matchmaking-queue" Kafka topic
 *  and persist them into two Redis structures:
 *
 *   1. Redis KV   — "player:{id}" → player JSON (for quick lookup)
 *   2. Redis ZSet — "queue:{mode}:{region}" → player JSON, score = joinedAt
 *                   (queried by {@link MatchmakingWorker} to find match candidates)
 *
 * Why Kafka here?
 *  Kafka decouples the Player Service (HTTP) from the Matchmaking Worker (scheduler).
 *  It also acts as a durable buffer — if the matchmaking service is temporarily down,
 *  player requests accumulate in Kafka and are processed once the service recovers.
 *  This is the key advantage over writing directly to Redis from the HTTP handler.
 *
 * Ack mode: MANUAL_IMMEDIATE — we commit the offset only after successfully writing
 * to Redis, ensuring no player is silently lost due to a Redis error.
 */
@Component
public class MatchmakingKafkaConsumer {

    private static final Logger log = LoggerFactory.getLogger(MatchmakingKafkaConsumer.class);

    private final RedisTemplate<String, String> redis;
    private final JsonUtil jsonUtil;

    public MatchmakingKafkaConsumer(RedisTemplate<String, String> redis, JsonUtil jsonUtil) {
        this.redis = redis;
        this.jsonUtil = jsonUtil;
    }

    /**
     * Listens on the "player-matchmaking-queue" Kafka topic.
     *
     * @param record The Kafka record containing the player JSON as its value.
     * @param ack    Manual acknowledgment — committed only after Redis writes succeed.
     */
    @KafkaListener(
            topics = "${matchmaking.kafka.topic:player-matchmaking-queue}",
            groupId = "${spring.kafka.consumer.group-id:matchmaking-service}"
    )
    public void consume(ConsumerRecord<String, String> record, Acknowledgment ack) {
        String playerJson = record.value();
        log.debug("[KafkaConsumer] 📥 Received record from partition {} offset {}",
                record.partition(), record.offset());

        // Deserialise the player JSON
        Player player = jsonUtil.fromJson(playerJson, Player.class).orElse(null);
        if (player == null) {
            log.error("[KafkaConsumer] ❌ Could not parse player JSON: {}", playerJson);
            ack.acknowledge(); // Ack to avoid infinite retry on malformed messages
            return;
        }

        try {
            // 1. Store individual player data for quick lookup
            redis.opsForValue().set(player.getPlayerId(), playerJson);

            // 2. Add player to the region+mode sorted set, scored by joinedAt
            //    so the ZSet is ordered chronologically (FIFO matching priority)
            String queueKey = "queue:%s:%s".formatted(player.getGameMode(), player.getRegion());
            redis.opsForZSet().add(queueKey, playerJson, player.getJoinedAt());

            log.info("[KafkaConsumer] ✅ Player {} stored in Redis queue '{}'",
                    player.getPlayerId(), queueKey);

            // Commit offset only after successful Redis write
            ack.acknowledge();

        } catch (Exception e) {
            log.error("[KafkaConsumer] ❌ Failed to store player {} in Redis: {}",
                    player.getPlayerId(), e.getMessage());
            // Do NOT ack — Kafka will redeliver this message on the next poll
        }
    }
}
