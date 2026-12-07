package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.users.TestMailTexts;
import java.time.Duration;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;

// The assembled application reads the texts and the settings; the fast tests work with copies of both.
class EmailConfirmationTextsIT extends IntegrationTestBase {

    private static final String LINK = "https://ilp.test/email-confirmation#the-value";

    @Autowired
    private MessageSource messages;

    @Autowired
    private LinkSettings settings;

    @Test
    void theRussianTextsAreReadInTheRightEncodingAndTheLinkStandsInItsPlace() {
        Locale russian = Locale.forLanguageTag("ru");

        assertThat(messages.getMessage(EmailConfirmation.SUBJECT, null, russian))
                .isEqualTo(TestMailTexts.RUSSIAN_SUBJECT_OF_EMAIL_CONFIRMATION);
        assertThat(messages.getMessage(EmailConfirmation.TEXT, new Object[] {LINK}, russian))
                .isEqualTo(TestMailTexts.russianTextOfEmailConfirmation(LINK));
    }

    @Test
    void theEnglishTextsCarryTheLinkInItsPlace() {
        assertThat(messages.getMessage(EmailConfirmation.SUBJECT, null, Locale.ENGLISH))
                .isEqualTo(TestMailTexts.ENGLISH_SUBJECT_OF_EMAIL_CONFIRMATION);
        assertThat(messages.getMessage(EmailConfirmation.TEXT, new Object[] {LINK}, Locale.ENGLISH))
                .isEqualTo(TestMailTexts.englishTextOfEmailConfirmation(LINK));
    }

    @Test
    void theTimeNamedInTheLettersIsTheTimeFromTheSettings() {
        long hours = settings.emailConfirmationLifetime().toHours();

        // The texts name the time in words, so a change of the setting alone must not pass unnoticed.
        assertThat(settings.emailConfirmationLifetime()).isEqualTo(Duration.ofHours(hours));
        assertThat(TestMailTexts.englishTextOfEmailConfirmation(LINK)).contains(" " + hours + " hours.");
        assertThat(TestMailTexts.russianTextOfEmailConfirmation(LINK))
                .contains(" " + hours + " \u0447\u0430\u0441\u0430.");
    }
}
