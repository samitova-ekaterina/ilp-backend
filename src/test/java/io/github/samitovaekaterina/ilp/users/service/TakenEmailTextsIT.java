package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.users.TestMailTexts;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;

// The assembled application reads the texts by its settings; the fast tests read them by a copy of the settings.
class TakenEmailTextsIT extends IntegrationTestBase {

    @Autowired
    private MessageSource messages;

    @Test
    void theRussianTextsAreReadInTheRightEncoding() {
        Locale russian = Locale.forLanguageTag("ru");

        assertThat(messages.getMessage(TakenEmailNotice.SUBJECT, null, russian))
                .isEqualTo(TestMailTexts.RUSSIAN_SUBJECT_OF_TAKEN_EMAIL);
        assertThat(messages.getMessage(TakenEmailNotice.TEXT, null, russian))
                .isEqualTo(TestMailTexts.RUSSIAN_TEXT_OF_TAKEN_EMAIL);
    }

    @Test
    void aLanguageWithoutTextsOfItsOwnGetsTheEnglishOnesWhateverTheLanguageOfTheServer() {
        Locale languageOfTheServer = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("ru"));
        try {
            assertThat(messages.getMessage(TakenEmailNotice.SUBJECT, null, Locale.forLanguageTag("lt")))
                    .isEqualTo(TestMailTexts.ENGLISH_SUBJECT_OF_TAKEN_EMAIL);
        } finally {
            Locale.setDefault(languageOfTheServer);
        }
    }
}
