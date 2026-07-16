package com.matchmaker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point for the Game Matchmaking Engine.
 *
 * Architecture overview:
 *  1. Player Service  – REST API accepts player join requests and publishes them to Kafka.
 *  2. Kafka           – Durable, async queue that decouples the Player Service from the
 *                       Matchmaking Worker.
 *  3. Matchmaking Consumer – @KafkaListener stores incoming players into a Redis Sorted Set
 *                       (queryable state grouped by region + mode).
 *  4. Matchmaking Worker   – @Scheduled task reads the Redis ZSet, runs CanMatch logic,
 *                       and publishes match events to Redis Pub/Sub.
 *  5. Notification Service – Redis Pub/Sub subscriber pushes match events to the correct
 *                       players over WebSocket.
 */
@SpringBootApplication
@EnableScheduling
public class MatchmakingEngineApplication {

    public static void main(String[] args) {
        SpringApplication.run(MatchmakingEngineApplication.class, args);
    }
}
