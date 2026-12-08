package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.security.UserSessions;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** The correction of a mistyped e-mail address while it is not confirmed: it asks for the current password. */
@Service
public class EmailCorrection {

    static final String EMAIL_CORRECTION = "email-correction";

    private static final EventLog EVENTS = EventLog.of(EmailCorrection.class);

    private final Accounts accounts;

    private final CurrentPassword currentPassword;

    private final AttemptCounter attemptCounter;

    private final UserSessions userSessions;

    private final EmailConfirmation emailConfirmation;

    public EmailCorrection(
            Accounts accounts,
            CurrentPassword currentPassword,
            AttemptCounter attemptCounter,
            UserSessions userSessions,
            EmailConfirmation emailConfirmation) {
        this.accounts = accounts;
        this.currentPassword = currentPassword;
        this.attemptCounter = attemptCounter;
        this.userSessions = userSessions;
        this.emailConfirmation = emailConfirmation;
    }

    /**
     * Replaces the address and sends a confirmation letter to the new one; the links sent to the earlier address
     * stop working. Returns what the session of the request has to remember now.
     */
    public SignedInUser correct(Long userId, String typedCurrentPassword, String typedEmail, String sessionToKeep) {
        // A session may outlive its account by a moment; such a person is not signed in any more.
        AppUser user = accounts.findById(userId).orElseThrow(() -> new RefusalException(ErrorCode.UNAUTHENTICATED));
        // Before the password is asked about: a confirmed address is not corrected here whatever the password.
        if (user.isEmailConfirmed()) {
            throw new RefusalException(ErrorCode.EMAIL_ALREADY_CONFIRMED);
        }
        if (!currentPassword.fits(user, typedCurrentPassword)) {
            throw new InvalidInputException(List.of(CurrentPassword.FAULT));
        }
        String email = EmailAddress.normalize(typedEmail);
        // A correction brings a letter, so it is counted for the new address as a request for a letter.
        Optional<Duration> pause = attemptCounter.tryAttempt(AttemptKind.LETTER_REQUEST, email);
        if (pause.isPresent()) {
            throw new RefusalException(ErrorCode.TOO_MANY_ATTEMPTS, pause.get());
        }
        AppUser corrected = saveTheAddress(userId, email);
        EVENTS.event(EMAIL_CORRECTION, userId);
        // A device signed in under the earlier address has to sign in anew.
        userSessions.closeOthers(userId, sessionToKeep);
        emailConfirmation.sendLetterTo(corrected);
        return SignedInUsers.of(corrected);
    }

    private AppUser saveTheAddress(Long userId, String email) {
        try {
            return accounts.correctEmail(userId, email);
        } catch (DataIntegrityViolationException refusedByTheDatabase) {
            // Another account took the address between the check and the saving: the database lets one in.
            if (accounts.findByEmail(email).isEmpty()) {
                throw refusedByTheDatabase;
            }
            throw new RefusalException(ErrorCode.EMAIL_TAKEN);
        }
    }
}
