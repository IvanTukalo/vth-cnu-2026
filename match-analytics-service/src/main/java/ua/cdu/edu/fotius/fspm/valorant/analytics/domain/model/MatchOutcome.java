package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

/**
 * Outcome of a competitive match.
 */
public enum MatchOutcome {
    WIN,
    LOSS;

    public static MatchOutcome fromBoolean(boolean isWin) {
        return isWin ? WIN : LOSS;
    }
}
