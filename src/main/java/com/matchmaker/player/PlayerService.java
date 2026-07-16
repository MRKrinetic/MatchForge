package com.matchmaker.player;

import com.matchmaker.util.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Player Service — handles business logic for matchmaking queue joins.
 *
 * Responsibilities:
 *  1. Stamp the player's joinedAt time if the client did not supply one.
 *  2. Publish the player JSON to the Kafka topic "player-matchmaking-queue".
 *
 * The Kafka topic acts as the asynchronous queue between the Player Service and
 * the Matchmaking Consumer. Redis is NOT written to here; the consumer is the
 * single writer for the Redis ZSet so there is no dual-write concern.
 */
@Service
public class PlayerService {

    private static final Logger log = LoggerFactory.getLogger(PlayerService.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final JsonUtil jsonUtil;

    @Value("${matchmaking.kafka.topic:player-matchmaking-queue}")
    private String topic;

    public PlayerService(KafkaTemplate<String, String> kafkaTemplate, JsonUtil jsonUtil) {
        this.kafkaTemplate = kafkaTemplate;
        this.jsonUtil = jsonUtil;
    }

    /**
     * Enqueues a player into the matchmaking pipeline via Kafka.
     *
     * @param player the incoming player request
     * @return the player object that was enqueued (with joinedAt stamped)
     * @throws IllegalStateException if JSON serialisation fails
     */
    public Player enqueue(Player player) {
        // Stamp join time server-side if the client didn't provide it
        if (player.getJoinedAt() == 0) {
            player.setJoinedAt(Instant.now().getEpochSecond());
        }

        String json = jsonUtil.toJson(player)
                .orElseThrow(() -> new IllegalStateException("Failed to serialise player: " + player.getPlayerId()));

        // Use playerId as Kafka partition key so messages from the same player
        // are always routed to the same partition (useful for dedup in future).
        kafkaTemplate.send(topic, player.getPlayerId(), json)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("[PlayerService] ❌ Failed to publish player {} to Kafka: {}",
                                player.getPlayerId(), ex.getMessage());
                    } else {
                        log.info("[PlayerService] 📤 Player {} published to Kafka topic '{}' partition {}",
                                player.getPlayerId(),
                                result.getRecordMetadata().topic(),
                                result.getRecordMetadata().partition());
                    }
                });

        return player;
    }
}
