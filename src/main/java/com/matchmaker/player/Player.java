package com.matchmaker.player;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Represents a player who has requested to join the matchmaking queue.
 *
 * <p>Field-by-field mapping to the Go struct:</p>
 * <pre>
 *  Go field    │ Java field  │ Description
 *  ────────────┼─────────────┼────────────────────────────────────────────────
 *  Player_id   │ playerId    │ Unique identifier for the player
 *  MMR         │ mmr         │ Matchmaking Rating – represents skill level
 *  Region      │ region      │ Geographic region (asia, europe, na, sa)
 *  Ping        │ ping        │ Current network latency in milliseconds
 *  JoinedAt    │ joinedAt    │ Unix timestamp of when the player joined the queue
 *  (new)       │ gameMode    │ Game mode (solo, duo, etc.) – required for queue key
 * </pre>
 *
 * <p>Jackson will serialise/deserialise this using snake_case field names
 * (configured globally in application.yml).</p>
 */
public class Player {

    @NotBlank(message = "player_id must not be blank")
    @JsonProperty("player_id")
    private String playerId;

    @Min(value = 0, message = "mmr must be >= 0")
    private int mmr;

    @NotBlank(message = "region must not be blank")
    private String region;

    @Min(value = 0, message = "ping must be >= 0")
    @Max(value = 1000, message = "ping must be <= 1000 ms")
    private int ping;

    @JsonProperty("joined_at")
    private long joinedAt;

    @NotBlank(message = "game_mode must not be blank")
    @JsonProperty("game_mode")
    private String gameMode;

    // ── Constructors ──────────────────────────────────────────────────────────

    public Player() {}

    public Player(String playerId, int mmr, String region, int ping, long joinedAt, String gameMode) {
        this.playerId = playerId;
        this.mmr = mmr;
        this.region = region;
        this.ping = ping;
        this.joinedAt = joinedAt;
        this.gameMode = gameMode;
    }

    // ── Getters & Setters ─────────────────────────────────────────────────────

    public String getPlayerId()            { return playerId; }
    public void setPlayerId(String id)     { this.playerId = id; }

    public int getMmr()                    { return mmr; }
    public void setMmr(int mmr)            { this.mmr = mmr; }

    public String getRegion()              { return region; }
    public void setRegion(String region)   { this.region = region; }

    public int getPing()                   { return ping; }
    public void setPing(int ping)          { this.ping = ping; }

    public long getJoinedAt()              { return joinedAt; }
    public void setJoinedAt(long joinedAt) { this.joinedAt = joinedAt; }

    public String getGameMode()            { return gameMode; }
    public void setGameMode(String mode)   { this.gameMode = mode; }

    @Override
    public String toString() {
        return "Player{id=%s, mmr=%d, region=%s, ping=%d, mode=%s}"
                .formatted(playerId, mmr, region, ping, gameMode);
    }
}
