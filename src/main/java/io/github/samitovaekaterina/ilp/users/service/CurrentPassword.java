package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import java.time.Duration;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** The current password a signed-in person names before a change of the password or of the address. */
@Service
public class CurrentPassword {

    /** The field of a form that carries the current password: one name in every form. */
    public static final String FIELD = "currentPassword";

    static final String INCORRECT = "incorrect";

    /** How a form with a wrong current password is answered: a fault of its field, not "not signed in". */
    static final Violation FAULT = new Violation(FIELD, INCORRECT);

    static final String PASSWORD_CHECK = "password-check";

    private static final EventLog EVENTS = EventLog.of(CurrentPassword.class);

    private final AttemptCounter attemptCounter;

    private final PasswordEncoder passwordEncoder;

    public CurrentPassword(AttemptCounter attemptCounter, PasswordEncoder passwordEncoder) {
        this.attemptCounter = attemptCounter;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Tells whether the typed password is the current password of the account. Wrong passwords in a row bring a pause.
     * Refuses every check during the pause and writes the refusal to the event log. A right password clears the count.
     * A wrong password is written to the event log too.
     */
    public boolean fits(AppUser user, String typed) {
        // Counted before it is checked: a session in the wrong hands must not serve to guess the password.
        Optional<Duration> pause = attemptCounter.tryAttempt(AttemptKind.PASSWORD_CHECK, user.getEmail());
        if (pause.isPresent()) {
            EVENTS.refusal(PASSWORD_CHECK, ErrorCode.TOO_MANY_ATTEMPTS, user.getId());
            throw new RefusalException(ErrorCode.TOO_MANY_ATTEMPTS, pause.get());
        }
        // Longer than any password the application accepts: it cannot fit, so it is wrong without the slow check.
        boolean checkable = typed.codePointCount(0, typed.length()) <= PasswordRules.MAX_LENGTH;
        if (!checkable || !passwordEncoder.matches(typed, user.getPasswordHash())) {
            // Written as a wrong password at sign-in is: the log shows that the password of an account is tried.
            EVENTS.refusal(PASSWORD_CHECK, ErrorCode.INVALID_CREDENTIALS, user.getId());
            return false;
        }
        attemptCounter.forget(AttemptKind.PASSWORD_CHECK, user.getEmail());
        return true;
    }
}
