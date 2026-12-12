package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Confirms that the e-mail address of an account belongs to its owner: a letter with a link that works once. */
@Service
public class EmailConfirmation {

    static final String SUBJECT = "mail.email-confirmation.subject";
    static final String TEXT = "mail.email-confirmation.text";

    /** The address of the screen the link opens, after the address of the front end. */
    static final String SCREEN_PATH = "/email-confirmation";

    static final LinkLetter LETTER = new LinkLetter(LinkPurpose.EMAIL_CONFIRMATION, SCREEN_PATH, SUBJECT, TEXT);

    static final String EMAIL_CONFIRMATION = "email-confirmation";

    private static final EventLog EVENTS = EventLog.of(EmailConfirmation.class);

    private final LinkLetters linkLetters;

    private final OneTimeLinks oneTimeLinks;

    private final Accounts accounts;

    private final AttemptCounter attemptCounter;

    private final Clock clock;

    public EmailConfirmation(
            LinkLetters linkLetters,
            OneTimeLinks oneTimeLinks,
            Accounts accounts,
            AttemptCounter attemptCounter,
            Clock clock) {
        this.linkLetters = linkLetters;
        this.oneTimeLinks = oneTimeLinks;
        this.accounts = accounts;
        this.attemptCounter = attemptCounter;
        this.clock = clock;
    }

    /**
     * The earlier links stop working, and the letter is sent in the background. An address confirmed in the meantime
     * gets no letter and no refusal; an account removed in the meantime is refused.
     */
    public void sendLetterTo(AppUser user) {
        try {
            linkLetters.send(user, LETTER);
        } catch (RefusalException refusal) {
            // Confirmed by a letter asked for on another device while the change was being saved: the aim is reached.
            if (refusal.getErrorCode() != ErrorCode.EMAIL_ALREADY_CONFIRMED) {
                throw refusal;
            }
        }
    }

    /**
     * Refuses a link used or replaced and one whose time has passed; a value from no letter is a fault of its field.
     * The link is used up in the same operation, and the confirmation is written to the event log.
     */
    @Transactional
    public void confirm(String value) {
        AppUser user = oneTimeLinks.use(value, LinkPurpose.EMAIL_CONFIRMATION);
        // The first moment stays: the address was confirmed then, and a link used later tells nothing new about it.
        if (!user.isEmailConfirmed()) {
            user.confirmEmail(clock.instant());
        }
        EVENTS.event(EMAIL_CONFIRMATION, user.getId());
    }

    /**
     * Refuses when the address is confirmed already or the account is gone, and every try during a pause. The earlier
     * links stop working, and the letter is sent in the background.
     */
    public void sendAgain(Long userId) {
        // A session may outlive its account by a moment; such a person is not signed in any more.
        AppUser user = accounts.findById(userId).orElseThrow(() -> new RefusalException(ErrorCode.UNAUTHENTICATED));
        // Answered at once and not counted; a confirmation finished after this reading is seen when the link is given.
        if (user.isEmailConfirmed()) {
            throw new RefusalException(ErrorCode.EMAIL_ALREADY_CONFIRMED);
        }
        // Counted for the address: otherwise the mailbox at it could be filled with such letters.
        Optional<Duration> pause = attemptCounter.tryAttempt(AttemptKind.LETTER_REQUEST, user.getEmail());
        if (pause.isPresent()) {
            throw new RefusalException(ErrorCode.TOO_MANY_ATTEMPTS, pause.get());
        }
        // Asked for by the person: an address confirmed in the meantime is answered as confirmed, not passed over.
        linkLetters.send(user, LETTER);
    }
}
