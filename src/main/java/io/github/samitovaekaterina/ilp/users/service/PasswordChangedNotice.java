package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.mail.service.MailQueue;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.Locale;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

/** Tells the owner of an account that its password was changed, so a change by someone else is noticed. */
@Service
public class PasswordChangedNotice {

    static final String SUBJECT = "mail.password-changed.subject";
    static final String TEXT = "mail.password-changed.text";

    private final MessageSource messages;

    private final LanguageService languageService;

    private final MailQueue mailQueue;

    public PasswordChangedNotice(MessageSource messages, LanguageService languageService, MailQueue mailQueue) {
        this.messages = messages;
        this.languageService = languageService;
        this.mailQueue = mailQueue;
    }

    /**
     * Sends the owner a letter that the password was changed. The letter is sent in the background. The answer does not
     * wait for it.
     */
    public void sendTo(AppUser owner) {
        Locale language = LetterLanguage.of(owner, languageService);
        String subject = messages.getMessage(SUBJECT, null, language);
        String text = messages.getMessage(TEXT, null, language);
        // Sent in the background and apart from the change: a letter that could not be sent does not undo it.
        mailQueue.sendLater(new Mail(owner.getEmail(), subject, text));
    }
}
