package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** The rules of sign-in: the pauses after failures and one answer to a wrong address and to a wrong password. */
@Service
public class SignInService {

    static final String SIGN_IN = "sign-in";

    private static final EventLog EVENTS = EventLog.of(SignInService.class);

    private final AttemptCounter attemptCounter;

    private final Accounts accounts;

    private final PasswordEncoder passwordEncoder;

    private final Clock clock;

    // A hash of a password nobody knows: an address without an account is checked against it.
    private final String hashForAnUnknownAddress;

    public SignInService(
            AttemptCounter attemptCounter, Accounts accounts, PasswordEncoder passwordEncoder, Clock clock) {
        this.attemptCounter = attemptCounter;
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.hashForAnUnknownAddress = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * Checks the address and the password and gives what the new session holds. Refuses every try during a pause.
     * Refuses an address and a password that do not fit, with one answer for both. A password longer than any accepted
     * is a fault of its field. Moves a user who has come of age to the adults, by the day in UTC. Replaces a hash made
     * with weaker settings. Writes the sign-in to the event log.
     */
    public SessionStart signIn(String typedEmail, String password) {
        String email = EmailAddress.normalize(typedEmail);
        // Counted before the password is looked at: for an address without an account too, so the answer tells
        // nothing about the account, and for a password of any length, so no attempt passes by the count or a pause.
        Optional<Duration> pause = attemptCounter.tryAttempt(AttemptKind.SIGN_IN, email);
        if (pause.isPresent()) {
            EVENTS.refusal(SIGN_IN, ErrorCode.TOO_MANY_ATTEMPTS, null);
            throw new RefusalException(ErrorCode.TOO_MANY_ATTEMPTS, pause.get());
        }
        // Longer than any password the application accepts: it cannot fit, and it is not worth a slow check.
        if (password.codePointCount(0, password.length()) > PasswordRules.MAX_LENGTH) {
            throw new InvalidInputException(List.of(new Violation("password", PasswordFault.SIZE.getCode())));
        }
        Optional<AppUser> user = accounts.findByEmail(email);
        // The check takes as long for an unknown address as for a wrong password: the time tells nothing either.
        String hash = user.map(AppUser::getPasswordHash).orElse(hashForAnUnknownAddress);
        boolean fits = passwordEncoder.matches(password, hash);
        if (user.isEmpty() || !fits) {
            // With the number of the account when the address has one: the log shows which account is being tried.
            EVENTS.refusal(
                    SIGN_IN,
                    ErrorCode.INVALID_CREDENTIALS,
                    user.map(AppUser::getId).orElse(null));
            throw new RefusalException(ErrorCode.INVALID_CREDENTIALS);
        }
        attemptCounter.forget(AttemptKind.SIGN_IN, email);
        // A hash made with weaker settings than the current ones is replaced while the password is at hand.
        if (passwordEncoder.upgradeEncoding(hash)) {
            hash = upgrade(user.get().getId(), password, hash);
        }
        // The day is the first day of the month after the 18th birthday; the person does not have to ask for it.
        LocalDate adultFrom = user.get().getAdultFrom();
        if (adultFrom != null && !LocalDate.now(clock).isBefore(adultFrom)) {
            accounts.moveToAdults(user.get().getId());
        }
        EVENTS.event(SIGN_IN, user.get().getId());
        return SignedInUsers.start(user.get(), hash);
    }

    // Returns the hash the session is let in by: the stronger one, or the one another request has saved meanwhile.
    private String upgrade(Long userId, String password, String checkedHash) {
        String stronger = passwordEncoder.encode(password);
        // Refused when the hash was replaced during the check: neither the old password nor a weaker hash comes back.
        if (accounts.replacePasswordHash(userId, checkedHash, stronger).isPresent()) {
            return stronger;
        }
        // Another sign-in may have saved its own stronger hash of the same password: then this sign-in fits it too.
        // An account removed in the meantime is checked against the hash nobody knows: it fits no password.
        String now = accounts.findById(userId).map(AppUser::getPasswordHash).orElse(hashForAnUnknownAddress);
        if (!passwordEncoder.matches(password, now)) {
            EVENTS.refusal(SIGN_IN, ErrorCode.INVALID_CREDENTIALS, userId);
            throw new RefusalException(ErrorCode.INVALID_CREDENTIALS);
        }
        return now;
    }
}
