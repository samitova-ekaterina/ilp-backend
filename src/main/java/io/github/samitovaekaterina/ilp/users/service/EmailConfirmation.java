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

    /** Hands over a letter with a new link; the links sent to the user before stop working. */
    public void sendLetterTo(AppUser user) {
        linkLetters.send(user, LETTER);
    }

    /** The value from the letter confirms the address; the link is used up in the same operation. */
    @Transactional
    public void confirm(String value) {
        AppUser user = oneTimeLinks.use(value, LinkPurpose.EMAIL_CONFIRMATION);
        // The first moment stays: the address was confirmed then, and a link used later tells nothing new about it.
        if (!user.isEmailConfirmed()) {
            user.confirmEmail(clock.instant());
        }
        EVENTS.event(EMAIL_CONFIRMATION, user.getId());
    }

    /** One more letter for a signed-in person whose address is not confirmed yet; repeated requests are paused. */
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
        sendLetterTo(user);
    }
}
