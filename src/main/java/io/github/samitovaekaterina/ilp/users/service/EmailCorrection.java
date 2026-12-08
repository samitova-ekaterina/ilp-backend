package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.common.security.UserSessions;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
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

    private final OneTimeLinks oneTimeLinks;

    public EmailCorrection(
            Accounts accounts,
            CurrentPassword currentPassword,
            AttemptCounter attemptCounter,
            UserSessions userSessions,
            EmailConfirmation emailConfirmation,
            OneTimeLinks oneTimeLinks) {
        this.accounts = accounts;
        this.currentPassword = currentPassword;
        this.attemptCounter = attemptCounter;
        this.userSessions = userSessions;
        this.emailConfirmation = emailConfirmation;
        this.oneTimeLinks = oneTimeLinks;
    }

    /**
     * Replaces the address and sends a confirmation letter to the new one; the links sent to the earlier address
     * stop working. Returns what the session of the request holds from now on: it is let in by the new address. A
     * wrong current password is named in one list with the faults the check of the form has found.
     */
    public SessionStart correct(
            Long userId,
            String typedCurrentPassword,
            String typedEmail,
            String sessionToKeep,
            List<Violation> faultsOfTheForm) {
        // A session may outlive its account by a moment; such a person is not signed in any more.
        AppUser user = accounts.findById(userId).orElseThrow(() -> new RefusalException(ErrorCode.UNAUTHENTICATED));
        // Before the password is asked about: a confirmed address is not corrected here whatever the password.
        if (user.isEmailConfirmed()) {
            throw new RefusalException(ErrorCode.EMAIL_ALREADY_CONFIRMED);
        }
        // Remembered before the check: the address is replaced only while the account has the hash the password fitted.
        String checkedHash = user.getPasswordHash();
        List<Violation> faults = new ArrayList<>(faultsOfTheForm);
        // A field the check of the form has named gets no second reason: its value may be missing altogether.
        Set<String> named = faultsOfTheForm.stream().map(Violation::field).collect(Collectors.toSet());
        if (!named.contains(CurrentPassword.FIELD) && !currentPassword.fits(user, typedCurrentPassword)) {
            faults.add(CurrentPassword.FAULT);
        }
        if (!faults.isEmpty()) {
            throw new InvalidInputException(faults);
        }
        String email = EmailAddress.normalize(typedEmail);
        // A correction brings a letter, so it is counted for the new address as a request for a letter.
        Optional<Duration> pause = attemptCounter.tryAttempt(AttemptKind.LETTER_REQUEST, email);
        if (pause.isPresent()) {
            throw new RefusalException(ErrorCode.TOO_MANY_ATTEMPTS, pause.get());
        }
        AppUser corrected = saveTheAddress(userId, checkedHash, email);
        EVENTS.event(EMAIL_CORRECTION, userId);
        // A device signed in under the earlier address has to sign in anew.
        userSessions.closeOthers(userId, sessionToKeep);
        emailConfirmation.sendLetterTo(corrected);
        return SignedInUsers.current(corrected);
    }

    private AppUser saveTheAddress(Long userId, String checkedHash, String email) {
        try {
            // In one operation with the new address: from that moment a link sent to the earlier one confirms nothing.
            return accounts.correctEmail(
                    userId,
                    checkedHash,
                    email,
                    owner -> oneTimeLinks.closeUnused(owner, LinkPurpose.EMAIL_CONFIRMATION));
        } catch (RefusalException refusal) {
            // The password was replaced, or the account is gone: either way the session that asks is over.
            if (refusal.getErrorCode() == ErrorCode.UNAUTHENTICATED) {
                EVENTS.refusal(EMAIL_CORRECTION, ErrorCode.UNAUTHENTICATED, userId);
            }
            throw refusal;
        } catch (DataIntegrityViolationException refusedByTheDatabase) {
            // Another account took the address between the check and the saving: the database lets one in.
            if (accounts.findByEmail(email).isEmpty()) {
                throw refusedByTheDatabase;
            }
            throw new RefusalException(ErrorCode.EMAIL_TAKEN);
        }
    }
}
