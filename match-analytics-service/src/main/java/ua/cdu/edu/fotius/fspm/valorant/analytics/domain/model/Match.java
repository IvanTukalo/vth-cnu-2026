package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;

import java.util.Objects;

/**
 * Aggregate Root for a completed competitive match and its recorded player outcome.
 */
public class Match {
    public static final int MIN_ROUND_MARGIN = 1;
    public static final int MAX_ROUND_MARGIN = 13;

    private final MatchId id;
    private final String rosterId;
    private final String mapName;
    private final MatchOutcome outcome;
    private final int roundMargin;
    private final MatchPlayerResult playerResult;

    public Match(
            MatchId id,
            String rosterId,
            String mapName,
            MatchOutcome outcome,
            int roundMargin,
            MatchPlayerResult playerResult) {
        if (rosterId == null || rosterId.isBlank()) {
            throw new DomainException("INVALID_ROSTER_ID", "RosterId is required");
        }
        if (mapName == null || mapName.isBlank()) {
            throw new DomainException("INVALID_MAP_NAME", "Map name is required");
        }
        if (roundMargin < MIN_ROUND_MARGIN || roundMargin > MAX_ROUND_MARGIN) {
            throw new DomainException(
                "INVALID_ROUND_MARGIN",
                "Round margin must be between " + MIN_ROUND_MARGIN + " and " + MAX_ROUND_MARGIN
            );
        }
        this.id = Objects.requireNonNull(id, "MatchId cannot be null");
        this.rosterId = rosterId.trim();
        this.mapName = mapName.trim();
        this.outcome = Objects.requireNonNull(outcome, "MatchOutcome cannot be null");
        this.roundMargin = roundMargin;
        this.playerResult = Objects.requireNonNull(playerResult, "MatchPlayerResult cannot be null");
    }

    public static Match recordNew(
            String rosterId,
            String mapName,
            boolean isWin,
            int roundMargin,
            String playerId,
            PlayerStats stats,
            RatingChange ratingChange) {
        MatchId matchId = MatchId.generate();
        MatchOutcome outcome = MatchOutcome.fromBoolean(isWin);
        MatchPlayerResult result = MatchPlayerResult.create(playerId, stats, ratingChange);
        return new Match(matchId, rosterId, mapName, outcome, roundMargin, result);
    }

    public MatchId getId() {
        return id;
    }

    public String getRosterId() {
        return rosterId;
    }

    public String getMapName() {
        return mapName;
    }

    public MatchOutcome getOutcome() {
        return outcome;
    }

    public int getRoundMargin() {
        return roundMargin;
    }

    public MatchPlayerResult getPlayerResult() {
        return playerResult;
    }
}
