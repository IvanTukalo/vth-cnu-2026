package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception;

/**
 * Domain exception representing a violation of business rules (invariants)
 * inside the Match Analytics bounded context.
 */
public class DomainException extends RuntimeException {
    private final String code;

    public DomainException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
