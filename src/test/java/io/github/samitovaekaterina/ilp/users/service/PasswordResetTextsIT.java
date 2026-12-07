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
class PasswordResetTextsIT extends IntegrationTestBase {

    private static final String LINK = "https://ilp.test/password-reset#the-value";

    @Autowired
    private MessageSource messages;

    @Autowired
    private LinkSettings settings;

    @Test
    void theRussianTextsAreReadInTheRightEncodingAndTheLinkStandsInItsPlace() {
        Locale russian = Locale.forLanguageTag("ru");

        assertThat(messages.getMessage(PasswordReset.SUBJECT, null, russian))
                .isEqualTo(TestMailTexts.RUSSIAN_SUBJECT_OF_PASSWORD_RESET);
        assertThat(messages.getMessage(PasswordReset.TEXT, new Object[] {LINK}, russian))
                .isEqualTo(TestMailTexts.russianTextOfPasswordReset(LINK));
        assertThat(messages.getMessage(PasswordChangedNotice.SUBJECT, null, russian))
                .isEqualTo(TestMailTexts.RUSSIAN_SUBJECT_OF_PASSWORD_CHANGED);
        assertThat(messages.getMessage(PasswordChangedNotice.TEXT, null, russian))
                .isEqualTo(TestMailTexts.RUSSIAN_TEXT_OF_PASSWORD_CHANGED);
    }

    @Test
    void theEnglishTextsCarryTheLinkInItsPlace() {
        assertThat(messages.getMessage(PasswordReset.SUBJECT, null, Locale.ENGLISH))
                .isEqualTo(TestMailTexts.ENGLISH_SUBJECT_OF_PASSWORD_RESET);
        assertThat(messages.getMessage(PasswordReset.TEXT, new Object[] {LINK}, Locale.ENGLISH))
                .isEqualTo(TestMailTexts.englishTextOfPasswordReset(LINK));
        assertThat(messages.getMessage(PasswordChangedNotice.SUBJECT, null, Locale.ENGLISH))
                .isEqualTo(TestMailTexts.ENGLISH_SUBJECT_OF_PASSWORD_CHANGED);
        assertThat(messages.getMessage(PasswordChangedNotice.TEXT, null, Locale.ENGLISH))
                .isEqualTo(TestMailTexts.ENGLISH_TEXT_OF_PASSWORD_CHANGED);
    }

    @Test
    void theTimeNamedInTheLetterIsTheTimeFromTheSettings() {
        // The texts name the time in words, so a change of the setting alone must not pass unnoticed.
        assertThat(settings.passwordResetLifetime()).isEqualTo(Duration.ofHours(1));
        assertThat(TestMailTexts.englishTextOfPasswordReset(LINK)).contains(" 1 hour ");
        assertThat(TestMailTexts.russianTextOfPasswordReset(LINK)).contains(" 1 \u0447\u0430\u0441 ");
    }
}
