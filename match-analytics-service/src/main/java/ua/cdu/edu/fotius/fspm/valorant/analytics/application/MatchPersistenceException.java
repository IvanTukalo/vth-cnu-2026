package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

/**
 * Application-level exception thrown when match persistence fails after external side effects.
 */
public class MatchPersistenceException extends RuntimeException {
    public MatchPersistenceException(String message, Throwable cause) {
        super(message, cause);
    }
}
