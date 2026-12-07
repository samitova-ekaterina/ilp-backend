package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.mail.service.MailService;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.Locale;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

/** Tells the owner of an address that someone tried to register with it. */
@Service
public class TakenEmailNotice {

    static final String SUBJECT = "mail.taken-email.subject";

    static final String TEXT = "mail.taken-email.text";

    private final MessageSource messages;

    private final LanguageService languageService;

    private final MailService mailService;

    public TakenEmailNotice(MessageSource messages, LanguageService languageService, MailService mailService) {
        this.messages = messages;
        this.languageService = languageService;
        this.mailService = mailService;
    }

    public void sendTo(AppUser owner) {
        // In the language of the screen of the owner; a language without texts of its own gets the English ones.
        Locale language = languageService
                .findCodeById(owner.getInterfaceLanguageId())
                .map(Locale::forLanguageTag)
                .orElse(Locale.ENGLISH);
        String subject = messages.getMessage(SUBJECT, null, language);
        String text = messages.getMessage(TEXT, null, language);
        // A letter that could not be sent does not change the answer: the mail service has written it to the log.
        mailService.send(new Mail(owner.getEmail(), subject, text));
    }
}
