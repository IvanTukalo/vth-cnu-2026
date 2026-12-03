package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryEntry;

import java.util.List;

/**
 * Outbound persistence port for Match aggregates and match history queries.
 */
public interface MatchRepository {
    void save(Match match);

    List<MatchHistoryEntry> findHistoryByPlayerId(String playerId);
}
