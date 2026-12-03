package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;

import java.util.Objects;
import java.util.UUID;

/**
 * Child Entity inside the Match aggregate representing a player's recorded performance and rating change.
 */
public class MatchPlayerResult {
    private final String id;
    private final String playerId;
    private final PlayerStats stats;
    private final RatingChange ratingChange;

    public MatchPlayerResult(String id, String playerId, PlayerStats stats, RatingChange ratingChange) {
        if (id == null || id.isBlank()) {
            throw new DomainException("INVALID_RESULT_ID", "MatchPlayerResult id cannot be null or blank");
        }
        if (playerId == null || playerId.isBlank()) {
            throw new DomainException("INVALID_PLAYER_ID", "PlayerId cannot be null or blank");
        }
        this.id = id.trim();
        this.playerId = playerId.trim();
        this.stats = Objects.requireNonNull(stats, "PlayerStats cannot be null");
        this.ratingChange = Objects.requireNonNull(ratingChange, "RatingChange cannot be null");
    }

    public static MatchPlayerResult create(String playerId, PlayerStats stats, RatingChange ratingChange) {
        return new MatchPlayerResult(UUID.randomUUID().toString(), playerId, stats, ratingChange);
    }

    public String getId() {
        return id;
    }

    public String getPlayerId() {
        return playerId;
    }

    public PlayerStats getStats() {
        return stats;
    }

    public RatingChange getRatingChange() {
        return ratingChange;
    }
}
