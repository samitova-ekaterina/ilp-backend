package io.github.samitovaekaterina.ilp.common.error;

import java.util.List;

/** The input breaks a rule of the application; every broken rule is named together with its field. */
public class InvalidInputException extends RuntimeException {

    private final transient List<Violation> violations;

    public InvalidInputException(List<Violation> violations) {
        // Only the number: a message with the fields could one day carry a value typed by the user into the log.
        super("The input breaks " + violations.size() + " rule(s)");
        this.violations = List.copyOf(violations);
    }

    public List<Violation> getViolations() {
        return violations;
    }

    /** The field to correct and the permanent name of the reason. */
    public record Violation(String field, String code) {}
}
