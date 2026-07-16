package com.matchmaker.player;

import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * REST controller for player-facing matchmaking operations.
 *
 * Endpoint:
 *   POST /api/queue/join
 *
 * Example request body:
 * <pre>
 * {
 *   "player_id": "player-123",
 *   "mmr": 1200,
 *   "region": "asia",
 *   "ping": 45,
 *   "game_mode": "solo"
 * }
 * </pre>
 *
 * The controller delegates entirely to {@link PlayerService} and returns
 * a confirmation response so the client knows the request was accepted.
 * The actual match notification will arrive later via WebSocket.
 */
@RestController
@RequestMapping("/api/queue")
public class PlayerController {

    private static final Logger log = LoggerFactory.getLogger(PlayerController.class);

    private final PlayerService playerService;

    public PlayerController(PlayerService playerService) {
        this.playerService = playerService;
    }

    /**
     * Accepts a player's matchmaking request and publishes it to Kafka.
     *
     * @param player request body (validated)
     * @return 202 Accepted with the stamped player object
     */
    @PostMapping("/join")
    public ResponseEntity<Map<String, Object>> joinQueue(@Valid @RequestBody Player player) {
        log.info("[PlayerController] ➡️  Join request from player: {}", player.getPlayerId());

        Player enqueued = playerService.enqueue(player);

        return ResponseEntity.accepted().body(Map.of(
                "status", "Waiting in Queue",
                "message", "Your matchmaking request has been accepted. You'll be notified via WebSocket when a match is found.",
                "player", enqueued
        ));
    }
}
