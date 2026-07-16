package com.matchmaker.matchmaking;

import com.matchmaker.player.Player;

import java.util.List;

/**
 * Represents a confirmed match between two or more players.
 *
 * <p>Field-by-field mapping to the Go struct:</p>
 * <pre>
 *  Go field  │ Java field │ Description
 *  ──────────┼────────────┼────────────────────────────────────────
 *  Id        │ id         │ UUID assigned to this match
 *  Players   │ players    │ List of matched Player objects
 *  Region    │ region     │ Region in which the match takes place
 * </pre>
 *
 * Stored in Redis under: "match:{id}"
 * Player IDs stored in:  "match_players:{id}"  (Redis Set)
 */
public class Match {

    private String id;
    private List<Player> players;
    private String region;

    // ── Constructors ──────────────────────────────────────────────────────────

    public Match() {}

    public Match(String id, List<Player> players, String region) {
        this.id = id;
        this.players = players;
        this.region = region;
    }

    // ── Getters & Setters ─────────────────────────────────────────────────────

    public String getId()                    { return id; }
    public void setId(String id)             { this.id = id; }

    public List<Player> getPlayers()         { return players; }
    public void setPlayers(List<Player> p)   { this.players = p; }

    public String getRegion()                { return region; }
    public void setRegion(String region)     { this.region = region; }

    @Override
    public String toString() {
        return "Match{id=%s, region=%s, players=%s}".formatted(id, region, players);
    }
}
