package io.github.samitovaekaterina.ilp.users.service;

import static io.github.samitovaekaterina.ilp.reference.TestLanguages.language;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.mail.service.RecordingMailService;
import io.github.samitovaekaterina.ilp.reference.TestLanguages;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.users.TestMailTexts;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TakenEmailNoticeTest {

    private static final long ENGLISH = 1;

    private static final long RUSSIAN = 2;

    private static final long LITHUANIAN = 3;

    private final RecordingMailService letters = new RecordingMailService();

    private final TakenEmailNotice notice = new TakenEmailNotice(
            TestMailTexts.source(),
            new LanguageService(TestLanguages.repositoryOf(
                    language(ENGLISH, "en", "English"),
                    language(RUSSIAN, "ru", "Russian"),
                    language(LITHUANIAN, "lt", "Lithuanian"))),
            letters);

    @Test
    void anOwnerWithTheRussianScreenGetsTheLetterInRussian() {
        notice.sendTo(ownerWithLanguage(RUSSIAN));

        assertThat(letters.letters())
                .containsExactly(new Mail(
                        "anna@example.com",
                        TestMailTexts.RUSSIAN_SUBJECT_OF_TAKEN_EMAIL,
                        TestMailTexts.RUSSIAN_TEXT_OF_TAKEN_EMAIL));
    }

    @Test
    void anOwnerWithTheEnglishScreenGetsTheLetterInEnglish() {
        notice.sendTo(ownerWithLanguage(ENGLISH));

        assertThat(letters.letters())
                .containsExactly(new Mail(
                        "anna@example.com",
                        TestMailTexts.ENGLISH_SUBJECT_OF_TAKEN_EMAIL,
                        TestMailTexts.ENGLISH_TEXT_OF_TAKEN_EMAIL));
    }

    @Test
    void aLanguageWithoutTextsOfItsOwnGetsTheEnglishLetter() {
        notice.sendTo(ownerWithLanguage(LITHUANIAN));

        assertThat(letters.letters())
                .extracting(Mail::subject)
                .containsExactly(TestMailTexts.ENGLISH_SUBJECT_OF_TAKEN_EMAIL);
    }

    @Test
    void anOwnerWhoseLanguageIsNotInTheListStillGetsTheLetterInEnglish() {
        long noSuchLanguage = 99;

        notice.sendTo(ownerWithLanguage(noSuchLanguage));

        assertThat(letters.letters())
                .extracting(Mail::subject)
                .containsExactly(TestMailTexts.ENGLISH_SUBJECT_OF_TAKEN_EMAIL);
    }

    private static AppUser ownerWithLanguage(long languageId) {
        return new AppUser(
                "anna@example.com",
                "not-a-hash",
                1L,
                AgeGroup.ADULT,
                RegistrationRole.LEARNER,
                languageId,
                Instant.parse("2026-12-04T10:00:00Z"),
                "Europe/Vilnius",
                null);
    }
}
