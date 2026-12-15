package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.UserSessions;
import io.github.samitovaekaterina.ilp.mail.service.MailQueue;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** A forgotten password: a letter with a link that works once, and a new password set by that link. */
@Service
public class PasswordReset {

    static final String SUBJECT = "mail.password-reset.subject";
    static final String TEXT = "mail.password-reset.text";

    /** The address of the screen the link opens, after the address of the front end. */
    static final String SCREEN_PATH = "/password-reset";

    static final LinkLetter LETTER = new LinkLetter(LinkPurpose.PASSWORD_RESET, SCREEN_PATH, SUBJECT, TEXT);

    static final String PASSWORD_RESET = "password-reset";

    private static final EventLog EVENTS = EventLog.of(PasswordReset.class);

    private final Accounts accounts;

    private final AttemptCounter attemptCounter;

    private final LinkLetters linkLetters;

    private final MailQueue mailQueue;

    private final OneTimeLinks oneTimeLinks;

    private final PasswordRules passwordRules;

    private final PasswordEncoder passwordEncoder;

    private final UserSessions userSessions;

    private final PasswordChangedNotice passwordChangedNotice;

    public PasswordReset(
            Accounts accounts,
            AttemptCounter attemptCounter,
            LinkLetters linkLetters,
            MailQueue mailQueue,
            OneTimeLinks oneTimeLinks,
            PasswordRules passwordRules,
            PasswordEncoder passwordEncoder,
            UserSessions userSessions,
            PasswordChangedNotice passwordChangedNotice) {
        this.accounts = accounts;
        this.attemptCounter = attemptCounter;
        this.linkLetters = linkLetters;
        this.mailQueue = mailQueue;
        this.oneTimeLinks = oneTimeLinks;
        this.passwordRules = passwordRules;
        this.passwordEncoder = passwordEncoder;
        this.userSessions = userSessions;
        this.passwordChangedNotice = passwordChangedNotice;
    }

    /**
     * Sends a letter with a link to set a new password. Refuses repeated requests for the address during a pause. The
     * letter goes only to a confirmed address of an account. It is prepared in the background, so the answer is the
     * same for any address.
     */
    public void sendLetterTo(String typedEmail) {
        String email = EmailAddress.normalize(typedEmail);
        // Counted for an address without an account too: a pause must not tell whether the account exists.
        Optional<Duration> pause = attemptCounter.tryAttempt(AttemptKind.LETTER_REQUEST, email);
        if (pause.isPresent()) {
            throw new RefusalException(ErrorCode.TOO_MANY_ATTEMPTS, pause.get());
        }
        // In the background, the search for the account included: the answer takes the same time for any address.
        mailQueue.prepareLater(() -> writeTheLetterFor(email));
    }

    private void writeTheLetterFor(String email) {
        // Until an address is confirmed the password is not changed by mail: the mailbox may be someone else's.
        accounts.findByEmail(email).filter(AppUser::isEmailConfirmed).ifPresent(user -> linkLetters.send(user, LETTER));
    }

    /**
     * Sets a new password by the value from a letter. Refuses a link used, replaced or out of time, a value from no
     * letter and a password against the rules. Ends every session of the user and lifts the pause of sign-in. Writes
     * the event to the log and sends the owner a letter about the change in the background.
     */
    public void setNewPassword(String value, String password) {
        // First and only by reading: a value from no letter costs neither the check of the password nor a hash.
        oneTimeLinks.check(value, LinkPurpose.PASSWORD_RESET);
        Optional<Violation> fault = passwordRules.violationOf(password);
        if (fault.isPresent()) {
            throw new InvalidInputException(List.of(fault.get()));
        }
        // Before the operation with the database: hashing is slow on purpose.
        String hash = passwordEncoder.encode(password);
        AppUser user = oneTimeLinks.use(
                value, LinkPurpose.PASSWORD_RESET, owner -> accounts.setPasswordByLink(owner.getId(), hash));
        EVENTS.event(PASSWORD_RESET, user.getId());
        // Whoever was signed in with the old password, on any device, is not signed in any more.
        userSessions.closeAll(user.getId());
        // A pause earned by wrong passwords would keep the owner out even with the new one.
        attemptCounter.forget(AttemptKind.SIGN_IN, user.getEmail());
        passwordChangedNotice.sendTo(user);
    }
}
