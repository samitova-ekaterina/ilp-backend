package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import io.github.samitovaekaterina.ilp.reference.service.BodySection;
import io.github.samitovaekaterina.ilp.reference.service.BodyValidator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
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
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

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

    // The 31 English words of parsing, each with its purpose: a lost or a changed one is seen by name. The words of the
    // scales came later and are listed in ExerciseScaleTablesIT.
    private static final List<String> ENGLISH_WORDS = List.of(
            "exercise_start: Exercise",
            "exercise_start: EX",
            "answer_key_start: Answer Key",
            "example_word: Example",
            "example_phrase: done for you",
            "example_phrase: as an example",
            "alternative_answer: or",
            "bank_word_repeat: more than once",
            "bank_word_repeat: more than one time",
            "bank_word_repeat: can be repeated",
            "bank_word_repeat: may be repeated",
            "exercise_reference: Exercise",
            "exercise_reference: Ex",
            "picture: picture",
            "picture: pictures",
            "picture: photo",
            "picture: photos",
            "picture: photograph",
            "picture: image",
            "picture: images",
            "picture: illustration",
            "support_text: Reading",
            "support_text: based on",
            "support_text: Read the passage below",
            "support_text: Look back at",
            "support_video: Watch the video",
            "support_video: Watch this video",
            "support_audio: Listen to",
            "support_audio: Follow this link for the listening",
            "support_audio: Listening Practice",
            "support_audio: (Listening Exercise)");

    private static final String MIGRATION = "db/changelog/migrations/0059_catalogue_and_recognition_words.sql";

    private static final String ENGLISH = "(SELECT id FROM core.language WHERE code = 'en')";

    private static final String OF_PARSING = " AND purpose NOT IN ('scale_named', 'grammar_construction')";

    // As the JSON columns are read: a fraction is not rounded, so a value just past a limit does not pass.
    private static final JsonMapper EXACT_JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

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
    void theRollbackGivesEveryOldNameBackInEachColumnAndTheMigrationTakesTheBodiesBackExactly() throws IOException {
        // All five names, deep in a list, as a value and in a list required outside a schema: only keys are names.
        String body = """
                {"parts": [{"id": "p1", "isExample": true, "clueNumber": 2, "givenLetters": "ab", "rightItems": ["x"],
                            "selectedPosition": 1, "note": "isExample", "required": ["clueNumber"]}],
                 "deep": {"list": [{"rightItems": [{"givenLetters": "c"}]}]}}""";
        String old = body.replace("\"isExample\": true", "\"is_example\": true")
                .replace("\"clueNumber\": 2", "\"clue_number\": 2")
                .replace("\"givenLetters\"", "\"given_letters\"")
                .replace("\"rightItems\"", "\"right_items\"")
                .replace("\"selectedPosition\"", "\"selected_position\"");
        String schema = """
                {"type": "object",
                 "required": ["isExample", "clueNumber", "givenLetters", "rightItems", "selectedPosition"],
                 "properties": {"isExample": {"type": "boolean"}, "clueNumber": {"type": "integer"},
                                "givenLetters": {"type": "string"}, "rightItems": {"type": "array"},
                                "selectedPosition": {"type": "integer"}}}""";
        String oldSchema = schema.replace("isExample", "is_example")
                .replace("clueNumber", "clue_number")
                .replace("givenLetters", "given_letters")
                .replace("rightItems", "right_items")
                .replace("selectedPosition", "selected_position");
        List<String[]> columns = List.of(
                new String[] {"core.exercise_type", "body_schema", schema, oldSchema},
                new String[] {"core.exercise", "shared_body", body, old},
                new String[] {"core.task", "body", body, old},
                new String[] {"core.answer", "content", body, old});
        String rollback = theRenamingInTheMigration(true);
        String migration = theRenamingInTheMigration(false);

        inATransactionThatIsUndone(database -> {
            for (String[] column : columns) {
                database.update(
                        "UPDATE %s SET %s = ?::jsonb WHERE id = (SELECT min(id) FROM %s)"
                                .formatted(column[0], column[1], column[0]),
                        column[2]);
            }
            database.execute(rollback);
            for (String[] column : columns) {
                assertThat(theFirstValue(database, column[0], column[1], column[3]))
                        .as(column[0])
                        .isTrue();
            }
            database.execute(migration);
            for (String[] column : columns) {
                assertThat(theFirstValue(database, column[0], column[1], column[2]))
                        .as(column[0])
                        .isTrue();
            }
        });
    }

    @Test
    void theRenamingStopsWhenAnObjectHasBothTheOldAndTheNewName() throws IOException {
        // Either way, one of the two values would be lost under one name.
        for (boolean back : List.of(false, true)) {
            String renaming = theRenamingInTheMigration(back);
            inATransactionThatIsUndone(database -> {
                database.update("UPDATE core.task SET body = jsonb_set(body, '{parts,0,is_example}', 'false')"
                        + " WHERE id = (SELECT min(id) FROM core.task)");
                assertThatThrownBy(() -> database.execute(renaming))
                        .isInstanceOf(DataAccessException.class)
                        .hasMessageContaining(
                                "Two keys of one object would get the name " + (back ? "is_example" : "isExample"));
            });
        }
    }

    @Test
    void theRenamingStopsWhenTwoNamesOfOneListRequiredWouldBecomeOne() throws IOException {
        // A schema whose list required names one key twice is refused by the schema check of the bodies.
        for (boolean back : List.of(false, true)) {
            String renaming = theRenamingInTheMigration(back);
            inATransactionThatIsUndone(database -> {
                database.update(
                        "UPDATE core.exercise_type SET body_schema = jsonb_set(body_schema,"
                                + " '{properties,body,properties,parts,items,required}',"
                                + " (body_schema #> '{properties,body,properties,parts,items,required}') || '[\"is_example\"]')"
                                + " WHERE id = (SELECT min(id) FROM core.exercise_type"
                                + " WHERE body_schema #> '{properties,body,properties,parts,items,required}' @> '[\"isExample\"]')");
                assertThatThrownBy(() -> database.execute(renaming))
                        .isInstanceOf(DataAccessException.class)
                        .hasMessageContaining(
                                "Two names of one list required would become " + (back ? "is_example" : "isExample"));
            });
        }
    }

    // The library passes a rule with a wrong value by in silence, so such a rule would check nothing.
    @Test
    void everySchemaOfTheCatalogueKeepsTheStandardOfSchemas() {
        Schema standard = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                .getSchema(SchemaLocation.of("https://json-schema.org/draft/2020-12/schema"));

        List<Map<String, Object>> types = owner.queryForList("SELECT code, body_schema::text FROM core.exercise_type");

        assertThat(types)
                .hasSize(34)
                .allSatisfy(type -> assertThat(standard.validate(EXACT_JSON.readTree((String) type.get("body_schema"))))
                        .as("%s", type.get("code"))
                        .isEmpty());
    }

    @Test
    void everyJsonValueOfTheTestDataFitsTheSchemaOfItsType() {
        BodyValidator validator = new BodyValidator();

        // An answer was given in the type the task was shown in; a task without a type has no schema and is left out.
        List<Map<String, Object>> values = owner.queryForList("""
                SELECT 'SHARED_BODY' AS section, e.id, t.code, t.body_schema::text AS schema, e.shared_body::text AS value
                  FROM core.exercise e
                  JOIN core.exercise_type t ON t.id = e.exercise_type_id
                 WHERE e.shared_body IS NOT NULL
                UNION ALL
                SELECT 'BODY', k.id, t.code, t.body_schema::text, k.body::text
                  FROM core.task k
                  JOIN core.exercise e ON e.id = k.exercise_id
                  JOIN core.exercise_type t ON t.id = e.exercise_type_id
                UNION ALL
                SELECT 'ANSWER_CONTENT', a.id, t.code, t.body_schema::text, a.content::text
                  FROM core.answer a
                  JOIN core.task k ON k.id = a.task_id
                  JOIN core.exercise e ON e.id = k.exercise_id
                  JOIN core.exercise_type t ON t.id = coalesce(a.shown_as_exercise_type_id, e.exercise_type_id)
                """);

        // The numbers are read apart from the joins above: a join that loses rows would check fewer values in silence.
        assertChecked(values, "SHARED_BODY", "core.exercise WHERE shared_body IS NOT NULL");
        assertChecked(values, "BODY", """
                core.task WHERE exercise_id NOT IN (SELECT id FROM core.exercise WHERE exercise_type_id IS NULL)""");
        assertChecked(values, "ANSWER_CONTENT", "core.answer");
        // The schemas of the type shown and of the type in the document are equal here, so the type itself is compared.
        List<Long> adapted = idsOf("core.answer WHERE shown_as_exercise_type_id IS NOT NULL");
        assertThat(values)
                .filteredOn(row -> row.get("section").equals("ANSWER_CONTENT"))
                .filteredOn(row -> adapted.contains((Long) row.get("id")))
                .extracting(row -> row.get("code"))
                .containsExactly("gap_bank_typed");
        for (Map<String, Object> row : values) {
            Map<String, Object> schema = asMap(row.get("schema"));
            Map<String, Object> value = asMap(row.get("value"));
            BodySection section = BodySection.valueOf((String) row.get("section"));
            assertThatCode(() -> validator.check(schema, section, value))
                    .as("%s %s", section, row.get("id"))
                    .doesNotThrowAnyException();
        }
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
    void eachNewTypeIsRecognisedByTheWordsAndTheFeaturesOfThePlan() {
        // The whole object is compared: features swapped between the two types or a feature left out are seen.
        assertThat(featuresAre("sentence_transformation", """
                        {"recognizable": true, "instruction_keywords": ["change", "rewrite", "combine", "negative"],
                         "bank": "absent", "layout": "sentences", "key_shape": "sentence_per_item"}
                        """)).isTrue();
        assertThat(featuresAre("mark_in_text", """
                        {"recognizable": true, "instruction_keywords": ["underline", "circle", "identify", "highlight"],
                         "bank": "absent", "layout": "sentences", "key_shape": "marked_fragments"}
                        """)).isTrue();
    }

    @Test
    void eachNewTypeHasFeaturesNoOtherTypeHas() {
        for (String code : List.of("sentence_transformation", "mark_in_text")) {
            // Without the row the comparison below would find nothing to compare and pass.
            assertThat(rowsWhere("core.exercise_type", "code = '" + code + "'"))
                    .as(code)
                    .isEqualTo(1);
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
        // The whole schema is compared: a list turned into an object or a required section left out are seen.
        assertThat(owner.queryForObject(
                        "SELECT body_schema = ?::jsonb FROM core.exercise_type WHERE code = 'mark_in_text'",
                        Boolean.class,
                        """
                        {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object", "properties": {
                          "body": {"type": "object", "required": ["parts"], "properties": {
                            "parts": {"type": "array", "minItems": 1, "items": {
                              "type": "object", "required": ["id", "key", "isExample"], "properties": {
                                "id": {"type": "string"},
                                "key": {"type": "array", "minItems": 1, "items": %1$s},
                                "isExample": {"type": "boolean"}}}}}},
                          "answer_content": {"type": "object", "required": ["parts"], "properties": {
                            "parts": {"type": "array", "items": {
                              "type": "object", "required": ["id", "marked"], "properties": {
                                "id": {"type": "string"},
                                "marked": {"type": "array", "items": %1$s}}}}}}}}
                        """.formatted("""
                                {"type": "object", "required": ["position", "length"], "properties": {
                                  "position": {"type": "integer", "minimum": 0},
                                  "length": {"type": "integer", "minimum": 1}}}""".strip())))
                .isTrue();
    }

    @Test
    void englishHasWordsForEveryPurposeOfParsingAndRussianHasNone() {
        assertThat(owner.queryForList(
                        "SELECT DISTINCT purpose FROM core.recognition_word WHERE language_id = " + ENGLISH
                                + OF_PARSING,
                        String.class))
                .containsExactlyInAnyOrderElementsOf(PURPOSES_OF_PARSING);
        assertThat(owner.queryForList(
                        "SELECT purpose || ': ' || phrase FROM core.recognition_word WHERE language_id = " + ENGLISH
                                + OF_PARSING,
                        String.class))
                .containsExactlyInAnyOrderElementsOf(ENGLISH_WORDS);
        assertThat(rowsWhere("core.recognition_word", "language_id = (SELECT id FROM core.language WHERE code = 'ru')"))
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
        assertRejected(word("scale_named", "zz names no scale", "NULL"), "ck_recognition_word__scale_when_named");
        assertRejected(word("title", "Unit", "NULL"), "ck_recognition_word__purpose");
        assertRejected(word("picture", " drawing", "NULL"), "ck_recognition_word__phrase_trimmed");
        assertRejected(word("picture", "", "NULL"), "ck_recognition_word__phrase_trimmed");

        // A word no list has: the words of the scales that are there stay as they are.
        owner.update(word("scale_named", "zz names grammar", grammar));
        try {
            assertThat(rowsWhere("core.recognition_word", "purpose = 'scale_named' AND phrase = 'zz names grammar'"))
                    .isEqualTo(1);
        } finally {
            owner.update("DELETE FROM core.recognition_word WHERE phrase = 'zz names grammar'");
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

    private static void assertChecked(List<Map<String, Object>> values, String section, String rows) {
        assertThat(values)
                .filteredOn(row -> row.get("section").equals(section))
                .extracting(row -> (Long) row.get("id"))
                .isNotEmpty()
                .containsExactlyInAnyOrderElementsOf(idsOf(rows));
    }

    private static List<Long> idsOf(String rows) {
        return owner.queryForList("SELECT id FROM " + rows, Long.class);
    }

    private static Map<String, Object> asMap(Object json) {
        return EXACT_JSON.readValue((String) json, new TypeReference<>() {});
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

    // The renaming as the migration file writes it: the change itself, or its rollback without the prefix.
    private static String theRenamingInTheMigration(boolean rollback) throws IOException {
        String text = new ClassPathResource(MIGRATION)
                .getContentAsString(StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
        String changeSet = text.split("--changeset ")[1];
        StringBuilder sql = new StringBuilder();
        for (String line : changeSet.substring(changeSet.indexOf('\n') + 1).split("\n")) {
            if (rollback && line.startsWith("--rollback")) {
                sql.append(line.replaceFirst("^--rollback ?", "")).append('\n');
            } else if (!rollback && !line.startsWith("--rollback")) {
                sql.append(line).append('\n');
            }
        }
        return sql.toString();
    }

    private static Boolean featuresAre(String code, String features) {
        return owner.queryForObject(
                "SELECT recognition_features = ?::jsonb FROM core.exercise_type WHERE code = ?",
                Boolean.class,
                features,
                code);
    }

    // One connection whose work is rolled back at the end, whatever happens: the database stays as the test found it.
    private static void inATransactionThatIsUndone(Consumer<JdbcTemplate> work) {
        try (Connection connection = owner.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try {
                work.accept(new JdbcTemplate(new SingleConnectionDataSource(connection, true)));
            } finally {
                connection.rollback();
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Boolean theFirstValue(JdbcTemplate database, String table, String column, String expected) {
        return database.queryForObject(
                "SELECT %s = ?::jsonb FROM %s WHERE id = (SELECT min(id) FROM %s)".formatted(column, table, table),
                Boolean.class,
                expected);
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
