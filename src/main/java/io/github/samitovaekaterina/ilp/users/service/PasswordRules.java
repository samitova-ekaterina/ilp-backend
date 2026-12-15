package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** The one place that knows which new password is accepted. */
@Service
public class PasswordRules {

    static final int MIN_LENGTH = 15;

    static final int MAX_LENGTH = 128;

    /** The field of a form that carries a new password: one name in every form. */
    public static final String FIELD = "password";

    private final LeakedPasswordFile leakedPasswordFile;

    private final LeakedPasswordService leakedPasswordService;

    public PasswordRules(LeakedPasswordFile leakedPasswordFile, LeakedPasswordService leakedPasswordService) {
        this.leakedPasswordFile = leakedPasswordFile;
        this.leakedPasswordService = leakedPasswordService;
    }

    /**
     * Checks a new password by the rules and gives the broken one as a fault of the form field. Asks Have I Been Pwned
     * only when the length fits and the list kept in the project lacks the password. Returns empty when the password
     * fits.
     */
    public Optional<Violation> violationOf(String password) {
        return faultOf(password).map(fault -> new Violation(FIELD, fault.getCode()));
    }

    /**
     * Checks a new password by the rules and gives the broken one. Asks Have I Been Pwned only when the length fits and
     * the list kept in the project lacks the password. Returns empty when the password fits.
     */
    public Optional<PasswordFault> faultOf(String password) {
        // Counted in characters as a person sees them, not in the units Java stores a string in.
        int length = password.codePointCount(0, password.length());
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            return Optional.of(PasswordFault.SIZE);
        }
        // The file first: it answers at once, and a password found in it is not sent to the service at all.
        if (leakedPasswordFile.contains(password) || leakedPasswordService.isLeaked(password)) {
            return Optional.of(PasswordFault.COMPROMISED);
        }
        return Optional.empty();
    }
}
