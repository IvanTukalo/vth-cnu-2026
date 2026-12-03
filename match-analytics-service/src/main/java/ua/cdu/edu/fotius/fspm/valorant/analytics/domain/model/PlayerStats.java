package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;

/**
 * Value Object encapsulating validated player performance metrics for a match.
 */
public record PlayerStats(int kills, int deaths, int assists, int combatScore, boolean isAfk) {
    public static final int MAX_REGULATION_DEATHS = 24;
    public static final int MAX_COMBAT_SCORE = 1000;

    public PlayerStats {
        if (kills < 0 || deaths < 0 || assists < 0 || combatScore < 0) {
            throw new DomainException("INVALID_PLAYER_STATS", "Match statistics cannot be negative");
        }
        if (deaths > MAX_REGULATION_DEATHS) {
            throw new DomainException("IMPOSSIBLE_MATCH_STATS", "Deaths cannot exceed " + MAX_REGULATION_DEATHS + " in a regulation match");
        }
        if (combatScore > MAX_COMBAT_SCORE) {
            throw new DomainException("INVALID_COMBAT_SCORE", "Combat score cannot exceed " + MAX_COMBAT_SCORE);
        }
    }
}
