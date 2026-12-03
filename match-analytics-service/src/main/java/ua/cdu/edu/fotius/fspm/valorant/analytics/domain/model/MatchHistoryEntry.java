package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

/**
 * Read-model projection representing a single match entry in a player's history.
 */
public record MatchHistoryEntry(
        String matchId,
        String mapName,
        String result,
        int deltaRR,
        String tierStatus) {}
