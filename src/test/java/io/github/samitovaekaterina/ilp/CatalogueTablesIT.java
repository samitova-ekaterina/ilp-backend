package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.sql.DataSource;
import liquibase.exception.LiquibaseException;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@Tag("integration")
class CatalogueTablesIT {

    private static final List<String> OLD_KEYS =
            List.of("is_example", "clue_number", "given_letters", "right_items", "selected_position");

    private static final List<String> PURPOSES_OF_PARSING = List.of(
            "exercise_start",
            "answer_key_start",
            "example_word",
            "example_phrase",
            "alternative_answer",
            "bank_word_repeat",
            "exercise_reference",
            "picture",
            "support_text",
            "support_video",
            "support_audio");

    private static final String MIGRATION = "db/changelog/migrations/0059_catalogue_and_recognition_words.sql";

    private static final String ENGLISH = "(SELECT id FROM core.language WHERE code = 'en')";

    private static JdbcTemplate owner;

    @BeforeAll
    static void buildADatabaseWithTheTestData() throws LiquibaseException {
        // Its own database: the keys are renamed in the bodies of the test data, which the shared database has not.
        DataSource database = TestDatabase.start().ownerDataSource();
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(database);
        liquibase.setChangeLog("classpath:db/changelog/db.changelog-master.yaml");
        // No context is named, so the change sets with test data are applied too.
        liquibase.setContexts("");
        liquibase.setResourceLoader(new DefaultResourceLoader());
        liquibase.afterPropertiesSet();
        owner = new JdbcTemplate(database);
    }

    @Test
    void noOldKeyIsLeftInTheFourColumnsAtAnyDepthNorInTheListsRequired() {
        for (String old : OLD_KEYS) {
            String path = "strict $.**." + old;
            assertThat(rowsWhere("core.exercise_type", "jsonb_path_exists(body_schema, '" + path + "')"))
                    .isZero();
            assertThat(rowsWhere(
                            "core.exercise_type",
                            "jsonb_path_exists(body_schema, 'strict $.**.required[*] ? (@ == \"" + old + "\")')"))
                    .isZero();
            assertThat(rowsWhere("core.exercise", "jsonb_path_exists(shared_body, '" + path + "')"))
                    .isZero();
            assertThat(rowsWhere("core.task", "jsonb_path_exists(body, '" + path + "')"))
                    .isZero();
            assertThat(rowsWhere("core.answer", "jsonb_path_exists(content, '" + path + "')"))
                    .isZero();
        }
    }

    @Test
    void theNewNamesStandWhereTheOldOnesStoodAndTheSectionsOfASchemaKeepTheirNames() {
        // 29 types had is_example before; the two new types have it too.
        assertThat(rowsWhere("core.exercise_type", "jsonb_path_exists(body_schema, 'strict $.**.isExample')"))
                .isEqualTo(31);
        assertThat(rowsWhere(
                        "core.exercise_type",
                        "jsonb_path_exists(body_schema, 'strict $.**.required[*] ? (@ == \"isExample\")')"))
                .isEqualTo(31);
        assertThat(rowsWhere("core.task", "jsonb_path_exists(body, 'strict $.**.isExample')"))
                .isEqualTo(15);
        assertThat(rowsWhere("core.exercise", "jsonb_path_exists(shared_body, 'strict $.**.rightItems')"))
                .isEqualTo(1);

        assertThat(rowsWhere("core.exercise_type", "body_schema -> 'properties' ? 'shared_body'"))
                .isEqualTo(19);
        assertThat(rowsWhere("core.exercise_type", "body_schema -> 'properties' ? 'body'"))
                .isEqualTo(34);
        assertThat(rowsWhere("core.exercise_type", "body_schema -> 'properties' ? 'answer_content'"))
                .isEqualTo(34);
    }

    @Test
    void theCheckOfTheMigrationPassesNowAndStopsOnAnOldKeyDeepInsideOrInAListRequired() throws IOException {
        String check = theCheckInTheMigration();
        assertThatCode(() -> owner.execute(check)).doesNotThrowAnyException();

        // Three levels down in a body, where a search by known paths would not look.
        assertStopped(
                "core.task",
                "body",
                "(SELECT min(id) FROM core.task)",
                "jsonb_set(body, '{deep}', '{\"one\": {\"two\": {\"is_example\": true}}}')",
                check,
                "The old key is_example is left in core.task.body");
        // Only as a string in a list required: the key itself was renamed.
        assertStopped(
                "core.exercise_type",
                "body_schema",
                "(SELECT id FROM core.exercise_type WHERE code = 'mark_in_text')",
                "jsonb_set(body_schema, '{properties,body,required}', '[\"parts\", \"clue_number\"]')",
                check,
                "The old key clue_number is left in a list required of core.exercise_type.body_schema");
        assertStopped(
                "core.answer",
                "content",
                "(SELECT min(id) FROM core.answer)",
                "'{\"parts\": [{\"id\": \"p1\", \"value\": \"x\", \"selected_position\": 3}]}'",
                check,
                "The old key selected_position is left in core.answer.content");
    }

    @Test
    void theTwoNewReasonsOfFlagsMakeEleven() {
        assertThat(owner.queryForObject("SELECT count(*) FROM core.flag_reason", Integer.class))
                .isEqualTo(11);
        assertThat(owner.queryForList(
                        "SELECT code || ': ' || name FROM core.flag_reason"
                                + " WHERE code IN ('bank_word_repeated', 'support_not_found') ORDER BY code",
                        String.class))
                .containsExactly(
                        "bank_word_repeated: Bank word used more than once",
                        "support_not_found: Supporting material not found");
    }

    @Test
    void theCatalogueHasThirtyFourTypesOfWhichTwentySevenAreRecognised() {
        assertThat(rowsWhere("core.exercise_type", "true")).isEqualTo(34);
        assertThat(rowsWhere("core.exercise_type", "(recognition_features ->> 'recognizable')::boolean"))
                .isEqualTo(27);
        assertThat(owner.queryForObject(
                        "SELECT count(DISTINCT recognition_features ->> 'key_shape') FROM core.exercise_type",
                        Integer.class))
                .isEqualTo(18);
        assertThat(owner.queryForObject(
                        "SELECT count(DISTINCT recognition_features ->> 'layout') FROM core.exercise_type",
                        Integer.class))
                .isEqualTo(17);
    }

    @Test
    void eachNewTypeHasFeaturesNoOtherTypeHas() {
        for (String code : List.of("sentence_transformation", "mark_in_text")) {
            Integer same = owner.queryForObject("""
                    SELECT count(*)
                      FROM core.exercise_type o, core.exercise_type n
                     WHERE n.code = ? AND o.code <> n.code
                       AND o.recognition_features ->> 'bank' = n.recognition_features ->> 'bank'
                       AND o.recognition_features ->> 'layout' = n.recognition_features ->> 'layout'
                       AND o.recognition_features ->> 'key_shape' = n.recognition_features ->> 'key_shape'
                    """, Integer.class, code);

            assertThat(same).as(code).isZero();
        }
    }

    @Test
    void aRewrittenSentenceIsTypedAsAWordIsAndMarkedWordsHaveTheirOwnWayOfShowing() {
        assertThat(owner.queryForObject("""
                        SELECT (SELECT body_schema FROM core.exercise_type WHERE code = 'word')
                             = (SELECT body_schema FROM core.exercise_type WHERE code = 'sentence_transformation')
                        """, Boolean.class)).isTrue();
        assertThat(owner.queryForList(
                        "SELECT code || ' ' || display_mode || ' ' || checking_mode FROM core.exercise_type"
                                + " WHERE code IN ('sentence_transformation', 'mark_in_text') ORDER BY code",
                        String.class))
                .containsExactly("mark_in_text mark_in_text automatic", "sentence_transformation text_entry automatic");
        assertRejected(
                "UPDATE core.exercise_type SET display_mode = 'mark_words' WHERE code = 'mark_in_text'",
                "ck_exercise_type__display_mode");
    }

    @Test
    void englishHasWordsForEveryPurposeOfParsingAndRussianHasNone() {
        assertThat(owner.queryForList(
                        "SELECT DISTINCT purpose FROM core.recognition_word WHERE language_id = " + ENGLISH,
                        String.class))
                .containsExactlyInAnyOrderElementsOf(PURPOSES_OF_PARSING);
        assertThat(rowsWhere("core.recognition_word", "language_id = (SELECT id FROM core.language WHERE code = 'ru')"))
                .isZero();
        // The words of the scales are rows of the next step; here there is only room for them.
        assertThat(rowsWhere("core.recognition_word", "purpose IN ('scale_named', 'grammar_construction')"))
                .isZero();
    }

    @Test
    void aWordOfAPurposeIsWrittenOnceWhateverItsLetterCase() {
        assertRejected(word("exercise_start", "EXERCISE", "NULL"), "uq_recognition_word__phrase");

        owner.update(word("example_word", "e.g.", "NULL"));
        try {
            assertThat(rowsWhere("core.recognition_word", "phrase = 'e.g.'")).isEqualTo(1);
        } finally {
            owner.update("DELETE FROM core.recognition_word WHERE phrase = 'e.g.'");
        }
    }

    @Test
    void onlyAWordThatNamesAScaleHasAScaleAndAPurposeComesFromTheList() {
        String grammar = "(SELECT id FROM core.scale WHERE code = 'grammar')";
        assertRejected(word("picture", "drawing", grammar), "ck_recognition_word__scale_when_named");
        assertRejected(word("scale_named", "grammar", "NULL"), "ck_recognition_word__scale_when_named");
        assertRejected(word("title", "Unit", "NULL"), "ck_recognition_word__purpose");
        assertRejected(word("picture", " drawing", "NULL"), "ck_recognition_word__phrase_trimmed");
        assertRejected(word("picture", "", "NULL"), "ck_recognition_word__phrase_trimmed");

        owner.update(word("scale_named", "grammar", grammar));
        try {
            assertThat(rowsWhere("core.recognition_word", "purpose = 'scale_named'"))
                    .isEqualTo(1);
        } finally {
            owner.update("DELETE FROM core.recognition_word WHERE purpose = 'scale_named'");
        }
    }

    @Test
    void theApplicationOnlyReadsTheWords() {
        assertThat(mayDo("ilp_read", "core.recognition_word", "SELECT")).isTrue();
        assertThat(mayDo("ilp_write", "core.recognition_word", "SELECT")).isTrue();
        for (String change : List.of("INSERT", "UPDATE", "DELETE")) {
            assertThat(mayDo("ilp_write", "core.recognition_word", change))
                    .as(change)
                    .isFalse();
        }
    }

    private static String word(String purpose, String phrase, String scale) {
        return "INSERT INTO core.recognition_word (language_id, purpose, phrase, scale_id) VALUES (%s, '%s', '%s', %s)"
                .formatted(ENGLISH, purpose, phrase, scale);
    }

    // Plants an old key in one row, runs the check and puts the row back as it was.
    private static void assertStopped(
            String table, String column, String row, String planted, String check, String message) {
        String before =
                owner.queryForObject("SELECT " + column + "::text FROM " + table + " WHERE id = " + row, String.class);
        owner.update("UPDATE " + table + " SET " + column + " = " + planted + " WHERE id = " + row);
        try {
            assertThatThrownBy(() -> owner.execute(check))
                    .isInstanceOf(DataAccessException.class)
                    .hasMessageContaining(message);
        } finally {
            owner.update("UPDATE " + table + " SET " + column + " = ?::jsonb WHERE id = " + row, before);
        }
    }

    // The check as the migration file writes it, between its own dollar quotes, so the test runs the text Liquibase
    // ran.
    private static String theCheckInTheMigration() throws IOException {
        String text = new ClassPathResource(MIGRATION).getContentAsString(StandardCharsets.UTF_8);
        int start = text.indexOf("DO $check$");
        int end = text.indexOf("$check$;", start + "DO $check$".length());
        assertThat(start).as("the check in %s", MIGRATION).isNotNegative();
        return text.substring(start, end + "$check$".length()).replace("\r\n", "\n");
    }

    private static Integer rowsWhere(String table, String condition) {
        return owner.queryForObject("SELECT count(*) FROM " + table + " WHERE " + condition, Integer.class);
    }

    private static Boolean mayDo(String role, String table, String action) {
        return owner.queryForObject("SELECT has_table_privilege(?, ?, ?)", Boolean.class, role, table, action);
    }

    private static void assertRejected(String statement, String nameInTheRefusal) {
        assertThatThrownBy(() -> owner.update(statement))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(nameInTheRefusal);
    }
}
