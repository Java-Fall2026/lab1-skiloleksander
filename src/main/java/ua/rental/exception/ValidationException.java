package ua.rental.exception;

import java.util.List;

import ua.rental.api.ViolationField;

public class ValidationException extends RuntimeException {
    private final List<ViolationField> violations;

    public ValidationException(String message, List<ViolationField> violations) {
        super(message);
        this.violations = violations == null ? List.of() : List.copyOf(violations);
    }

    public ValidationException(String message, Throwable cause, List<ViolationField> violations) {
        super(message, cause);
        this.violations = violations == null ? List.of() : List.copyOf(violations);
    }

    public List<ViolationField> getViolations() {
        return violations;
    }
}
