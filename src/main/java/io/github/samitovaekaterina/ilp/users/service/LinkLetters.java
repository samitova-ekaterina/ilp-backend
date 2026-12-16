package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.mail.service.MailQueue;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

/** Writes the letters with a link that works once and hands them over to be sent in the background. */
@Service
public class LinkLetters {

    private static final Logger log = LoggerFactory.getLogger(LinkLetters.class);

    private final OneTimeLinks oneTimeLinks;

    private final LinkSettings settings;

    private final MessageSource messages;

    private final LanguageService languageService;

    private final MailQueue mailQueue;

    public LinkLetters(
            OneTimeLinks oneTimeLinks,
            LinkSettings settings,
            MessageSource messages,
            LanguageService languageService,
            MailQueue mailQueue) {
        this.oneTimeLinks = oneTimeLinks;
        this.settings = settings;
        this.messages = messages;
        this.languageService = languageService;
        this.mailQueue = mailQueue;
    }

    /**
     * Sends the user a letter with a new link of the given kind. The earlier links of this kind stop working. The
     * letter is sent in the background. Without the address of the front end nothing is sent. Refuses what
     * {@link OneTimeLinks#issue} refuses.
     */
    public void send(AppUser user, LinkLetter letter) {
        if (!settings.hasScreenAddress()) {
            log.warn("A letter with a link was not sent: the address of the front end is not set");
            return;
        }
        // The address and the language come with the link: a letter must not carry a new link to an earlier address.
        IssuedLink issued = oneTimeLinks.issue(user, letter.purpose(), settings.lifetimeOf(letter.purpose()));
        Locale language = LetterLanguage.of(issued.owner(), languageService);
        String subject = messages.getMessage(letter.subject(), null, language);
        String link = settings.linkTo(letter.screenPath(), issued.value());
        String text = messages.getMessage(letter.text(), new Object[] {link}, language);
        mailQueue.sendLater(new Mail(issued.owner().getEmail(), subject, text));
    }
}
