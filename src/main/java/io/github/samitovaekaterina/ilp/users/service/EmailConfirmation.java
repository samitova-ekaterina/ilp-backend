package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.mail.service.MailQueue;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Confirms that the e-mail address of an account belongs to its owner: a letter with a link that works once. */
@Service
public class EmailConfirmation {

    static final String SUBJECT = "mail.email-confirmation.subject";
    static final String TEXT = "mail.email-confirmation.text";

    /** The address of the screen the link opens, after the address of the front end. */
    static final String SCREEN_PATH = "/email-confirmation";

    private static final Logger log = LoggerFactory.getLogger(EmailConfirmation.class);

    private final OneTimeLinks oneTimeLinks;

    private final LinkSettings settings;

    private final MessageSource messages;

    private final LanguageService languageService;

    private final MailQueue mailQueue;

    private final Accounts accounts;

    private final AttemptCounter attemptCounter;

    private final Clock clock;

    public EmailConfirmation(
            OneTimeLinks oneTimeLinks,
            LinkSettings settings,
            MessageSource messages,
            LanguageService languageService,
            MailQueue mailQueue,
            Accounts accounts,
            AttemptCounter attemptCounter,
            Clock clock) {
        this.oneTimeLinks = oneTimeLinks;
        this.settings = settings;
        this.messages = messages;
        this.languageService = languageService;
        this.mailQueue = mailQueue;
        this.accounts = accounts;
        this.attemptCounter = attemptCounter;
        this.clock = clock;
    }

    /** Hands over a letter with a new link; the links sent to the user before stop working. */
    public void sendLetterTo(AppUser user) {
        if (!settings.hasScreenAddress()) {
            log.warn("A letter with a link was not sent: the address of the front end is not set");
            return;
        }
        String value = oneTimeLinks.issue(user, LinkPurpose.EMAIL_CONFIRMATION, settings.emailConfirmationLifetime());
        Locale language = LetterLanguage.of(user, languageService);
        String subject = messages.getMessage(SUBJECT, null, language);
        String text = messages.getMessage(TEXT, new Object[] {settings.linkTo(SCREEN_PATH, value)}, language);
        mailQueue.sendLater(new Mail(user.getEmail(), subject, text));
    }

    /** The value from the letter confirms the address; the link is used up in the same operation. */
    @Transactional
    public void confirm(String value) {
        AppUser user = oneTimeLinks.use(value, LinkPurpose.EMAIL_CONFIRMATION);
        user.confirmEmail(clock.instant());
    }

    /** One more letter for a signed-in person whose address is not confirmed yet; repeated requests are paused. */
    public void sendAgain(Long userId) {
        // A session may outlive its account by a moment; such a person is not signed in any more.
        AppUser user = accounts.findById(userId).orElseThrow(() -> new RefusalException(ErrorCode.UNAUTHENTICATED));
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
