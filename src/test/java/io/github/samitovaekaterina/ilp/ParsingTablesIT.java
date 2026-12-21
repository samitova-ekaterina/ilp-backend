package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import liquibase.exception.LiquibaseException;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@Tag("integration")
class ParsingTablesIT {

    private static final String FORM_OF_A_PUBLIC_CODE = "[2-9A-HJKMNP-Z]{10}";

    private static final String THE_FIRST_MATERIAL = "(SELECT min(id) FROM core.material)";

    private static final String THE_LAST_MATERIAL = "(SELECT max(id) FROM core.material)";

    // The runs a test adds start in this year, later than every run of the test data, and are removed after it.
    private static final String ADDED_RUNS_START = "TIMESTAMPTZ '2030-01-01 10:00Z'";

    private static final String MIGRATION = "db/changelog/migrations/0058_parsing_run_and_exercise_columns.sql";

    private static JdbcTemplate owner;

    @BeforeAll
    static void buildADatabaseWithTheTestData() throws LiquibaseException {
        // Its own database: the one the other tests share has no test data, and the migration under test fills the
        // rows that existed before it.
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

    @AfterEach
    void removeTheAddedRuns() {
        owner.update("DELETE FROM core.parsing_run WHERE started_at >= " + ADDED_RUNS_START);
    }

    @Test
    void aSecondRunWithoutAnOutcomeOfOneMaterialIsRejected() {
        addRun(THE_FIRST_MATERIAL, "NULL", "NULL");

        assertRejected(runOf(THE_FIRST_MATERIAL, "NULL", "NULL"), "uq_parsing_run__open");
    }

    @Test
    void anOpenRunOfAnotherMaterialAndFinishedRunsBesideAnOpenOneAreAccepted() {
        addRun(THE_FIRST_MATERIAL, "NULL", "NULL");
        addRun(THE_LAST_MATERIAL, "NULL", "NULL");
        addRun(THE_FIRST_MATERIAL, "'failed'", "NULL");
        addRun(THE_FIRST_MATERIAL, "'completed'", "'{}'");

        assertThat(addedRunsOf(THE_FIRST_MATERIAL)).isEqualTo(3);
        assertThat(addedRunsOf(THE_LAST_MATERIAL)).isEqualTo(1);
    }

    @Test
    void theOutcomeFailedIsAcceptedAndAFifthValueIsNot() {
        addRun(THE_FIRST_MATERIAL, "'failed'", "NULL");

        assertRejected(runOf(THE_FIRST_MATERIAL, "'cancelled'", "NULL"), "ck_parsing_run__outcome");
    }

    @Test
    void onlyACompletedRunHasTheListOfPagesWithoutText() {
        String rule = "ck_parsing_run__pages_without_text_when_completed";
        assertRejected(runOf(THE_FIRST_MATERIAL, "'completed'", "NULL"), rule);
        assertRejected(runOf(THE_FIRST_MATERIAL, "NULL", "'{}'"), rule);
        for (String outcome : List.of("'failed'", "'timed_out'", "'text_not_extracted'")) {
            assertRejected(runOf(THE_FIRST_MATERIAL, outcome, "'{3}'"), rule);
        }
    }

    @Test
    void theListHoldsOnlyNumbersOfPagesGreaterThanZero() {
        String rule = "ck_parsing_run__pages_without_text_positive";
        assertRejected(runOf(THE_FIRST_MATERIAL, "'completed'", "'{0}'"), rule);
        assertRejected(runOf(THE_FIRST_MATERIAL, "'completed'", "'{4,-2}'"), rule);
        // An empty element passes the comparison with every element, so the rule names it on its own.
        assertRejected(runOf(THE_FIRST_MATERIAL, "'completed'", "'{3,NULL}'"), rule);

        addRun(THE_FIRST_MATERIAL, "'completed'", "'{}'");
        addRun(THE_FIRST_MATERIAL, "'completed'", "'{2,7}'");

        assertThat(addedRunsOf(THE_FIRST_MATERIAL)).isEqualTo(2);
    }

    @Test
    void theCompletedRunsThatExistedGetAnEmptyListAndTheOthersNone() {
        List<String> completed = owner.queryForList(
                "SELECT pages_without_text::text FROM core.parsing_run WHERE outcome = 'completed'", String.class);
        List<String> others = owner.queryForList(
                "SELECT pages_without_text::text FROM core.parsing_run WHERE outcome <> 'completed'", String.class);

        assertThat(completed).hasSize(3).containsOnly("{}");
        assertThat(others).hasSize(2).containsOnlyNulls();
    }

    @Test
    void anExerciseHasATitleOrNoneAndAnEmptyTitleIsRejected() {
        String theFirst = "(SELECT min(id) FROM core.exercise)";
        assertThat(owner.queryForList("SELECT title FROM core.exercise", String.class))
                .hasSize(10)
                .containsOnlyNulls();
        try {
            owner.update("UPDATE core.exercise SET title = 'Gerund or Infinitive?' WHERE id = " + theFirst);

            assertThat(owner.queryForObject("SELECT title FROM core.exercise WHERE id = " + theFirst, String.class))
                    .isEqualTo("Gerund or Infinitive?");
            assertRejected(
                    "UPDATE core.exercise SET title = '' WHERE id = " + theFirst, "ck_exercise__title_not_empty");
        } finally {
            owner.update("UPDATE core.exercise SET title = NULL WHERE id = " + theFirst);
        }
    }

    @Test
    void everyMaterialExerciseAndFlagThatExistedHasAPublicCodeOfItsOwn() {
        assertThat(publicCodesOf("material")).hasSize(5).doesNotHaveDuplicates().allMatch(this::hasTheForm);
        assertThat(publicCodesOf("exercise"))
                .hasSize(10)
                .doesNotHaveDuplicates()
                .allMatch(this::hasTheForm);
        assertThat(publicCodesOf("flag")).hasSize(10).doesNotHaveDuplicates().allMatch(this::hasTheForm);
    }

    @Test
    void aPublicCodeOfAnotherFormIsRejected() {
        for (String table : List.of("material", "exercise", "flag")) {
            String change = "UPDATE core.%1$s SET public_code = '%2$s' WHERE id = (SELECT min(id) FROM core.%1$s)";
            // A code of the right form passes, so each refusal below comes from its one changed character.
            assertAccepted(change.formatted(table, "K7WQM2XR23"));
            // 0, 1, I, L, O and small letters are not in the alphabet; eight characters are a code of an invitation.
            for (String code : List.of(
                    "K7WQM2XR20",
                    "K7WQM2XR21",
                    "K7WQM2XR2I",
                    "K7WQM2XR2L",
                    "K7WQM2XR2O",
                    "K7WQM2XR2a",
                    "K7WQM2XR",
                    "K7WQM2XR234")) {
                assertRejected(change.formatted(table, code), "ck_" + table + "__public_code");
            }
        }
    }

    @Test
    void twoRowsCannotShareAPublicCodeAndARowCannotGoWithoutOne() {
        for (String table : List.of("material", "exercise", "flag")) {
            assertRejected("""
                    UPDATE core.%1$s
                       SET public_code = (SELECT public_code FROM core.%1$s ORDER BY id LIMIT 1)
                     WHERE id = (SELECT max(id) FROM core.%1$s)
                    """.formatted(table), "uq_" + table + "__public_code");
            assertRejected(
                    "UPDATE core.%1$s SET public_code = NULL WHERE id = (SELECT min(id) FROM core.%1$s)"
                            .formatted(table),
                    "public_code");
        }
    }

    @Test
    void theRollbackOfTheOutcomeFailedStopsWhileARunHasIt() throws IOException {
        addRun(THE_FIRST_MATERIAL, "'failed'", "NULL");
        List<String> rollback = rollbackOf("0058-parsing-run-outcome-failed");

        // The first statement brings back the check without failed; the run that has it makes the database refuse.
        assertThat(rollback).isNotEmpty();
        assertRejected(rollback.getFirst(), "ck_parsing_run__outcome");
        assertThat(addedRunsOf(THE_FIRST_MATERIAL)).isEqualTo(1);
    }

    @Test
    void aSupportingMaterialHoldsWhatItsKindAndOriginNeed() {
        Long run = anAddedRun();
        String rule = "ck_support_material__text_or_address";
        assertRejected(support(run, "'text'", "'document'", "NULL", "NULL", "NULL", "3"), rule);
        assertRejected(support(run, "'video'", "'document'", "NULL", "'Some text'", "NULL", "3"), rule);
        assertRejected(support(run, "'audio'", "'author'", "NULL", "NULL", "NULL", "NULL"), rule);
        String page = "ck_support_material__page_from_the_document";
        assertRejected(support(run, "'video'", "'document'", "NULL", "NULL", "'https://example.com/v'", "NULL"), page);
        assertRejected(support(run, "'video'", "'author'", "NULL", "NULL", "'https://example.com/v'", "3"), page);
        assertRejected(
                support(run, "'text'", "'document'", "NULL", "'Some text'", "NULL", "0"),
                "ck_support_material__source_page_positive");
        assertRejected(
                support(run, "'text'", "'document'", "''", "'Some text'", "NULL", "3"),
                "ck_support_material__texts_not_empty");
        // A text with its text and no page holds every other rule: only the rule of the author refuses it.
        assertRejected(
                support(run, "'text'", "'author'", "NULL", "'Some text'", "NULL", "NULL"),
                "ck_support_material__author_gives_a_link");
        // Every other rule holds for these two rows, so the refusal can come only from the list of values.
        assertRejected(
                support(run, "'picture'", "'document'", "NULL", "NULL", "'https://example.com/p'", "3"),
                "ck_support_material__kind");
        assertRejected(
                support(run, "'text'", "'found'", "NULL", "'Some text'", "NULL", "NULL"),
                "ck_support_material__origin");

        owner.update(support(run, "'text'", "'document'", "NULL", "'Some text'", "NULL", "3"));
        owner.update(support(run, "'video'", "'document'", "'A talk'", "NULL", "'https://example.com/v'", "4"));
        owner.update(support(run, "'audio'", "'author'", "NULL", "NULL", "'https://example.com/a'", "NULL"));

        assertThat(supportsOf(run)).isEqualTo(3);
    }

    @Test
    void aMissingSupportingMaterialIsKnownOnlyByItsTitle() {
        Long run = anAddedRun();
        String rule = "ck_support_material__missing_has_only_a_title";
        assertRejected(support(run, "'text'", "'missing'", "NULL", "NULL", "NULL", "NULL"), rule);
        assertRejected(
                support(run, "'text'", "'missing'", "'Stephanie''s Story'", "'Some text'", "NULL", "NULL"), rule);
        assertRejected(
                support(run, "'video'", "'missing'", "'A talk'", "NULL", "'https://example.com/v'", "NULL"), rule);

        owner.update(support(run, "'text'", "'missing'", "'Stephanie''s Story'", "NULL", "NULL", "NULL"));

        assertThat(supportsOf(run)).isEqualTo(1);
    }

    @Test
    void anExerciseRestsOnASupportingMaterialOnceAndBothGoAwayWithTheMaterial() {
        Long material = owner.queryForObject("""
                INSERT INTO core.material (owner_user_id, name, file_location, file_size_bytes, page_count,
                                           has_text_layer, study_language_id, processing_status, uploaded_at,
                                           public_code, rights_confirmed_at)
                SELECT owner_user_id, 'To be deleted', 'materials/to-be-deleted.pdf', 1000, 2, true,
                       study_language_id, 'parsed', now(), 'PRSTBXDEK2', now()
                  FROM core.material WHERE id = %s
                RETURNING id
                """.formatted(THE_FIRST_MATERIAL), Long.class);
        try {
            Long run = owner.queryForObject(
                    runOf(String.valueOf(material), "'completed'", "'{}'") + " RETURNING id", Long.class);
            Long exercise = owner.queryForObject("""
                    INSERT INTO core.exercise (parsing_run_id, status, instruction_text, source_page, public_code)
                    VALUES (?, 'draft', 'Read the passage below and answer the questions.', 1, 'PRSTBXEXR2')
                    RETURNING id
                    """, Long.class, run);
            Long support = owner.queryForObject(
                    support(run, "'text'", "'document'", "NULL", "'Some text'", "NULL", "1") + " RETURNING id",
                    Long.class);
            owner.update(link(exercise, support, run));
            assertRejected(link(exercise, support, run), "pk_exercise_support_material");

            owner.update("DELETE FROM core.material WHERE id = ?", material);

            assertThat(rowsWhere("core.support_material", "id = " + support)).isZero();
            assertThat(rowsWhere("core.exercise_support_material", "support_material_id = " + support))
                    .isZero();
            assertThat(rowsWhere("core.exercise", "id = " + exercise)).isZero();
        } finally {
            owner.update("DELETE FROM core.material WHERE id = ?", material);
        }
    }

    @Test
    void anExerciseRestsOnlyOnWhatItsOwnRunFoundEvenInAnotherRunOfTheSameDocument() {
        Long exerciseRun = owner.queryForObject(
                "SELECT min(id) FROM core.parsing_run WHERE material_id = " + THE_FIRST_MATERIAL, Long.class);
        Long exercise = owner.queryForObject(
                "SELECT min(id) FROM core.exercise WHERE parsing_run_id = ?", Long.class, exerciseRun);
        Long laterRunOfTheSameDocument = anAddedRun();
        Long runOfAnotherDocument =
                owner.queryForObject(runOf(THE_LAST_MATERIAL, "'completed'", "'{}'") + " RETURNING id", Long.class);

        for (Long run : List.of(laterRunOfTheSameDocument, runOfAnotherDocument)) {
            Long support = owner.queryForObject(
                    support(run, "'text'", "'document'", "NULL", "'Some text'", "NULL", "1") + " RETURNING id",
                    Long.class);
            // Named with either run, the link misses one of its two sides.
            assertRejected(link(exercise, support, exerciseRun), "fk_exercise_support_material__support_material");
            assertRejected(link(exercise, support, run), "fk_exercise_support_material__exercise");
        }
    }

    @Test
    void anExerciseDependsOnlyOnAnExerciseOfItsOwnRunAndTheDependenciesThatExistedGotTheirRun() {
        assertThat(rowsWhere(
                        "core.exercise_dependency d",
                        "d.parsing_run_id = (SELECT e.parsing_run_id FROM core.exercise e"
                                + " WHERE e.id = d.dependent_exercise_id)"))
                .isEqualTo(rowsWhere("core.exercise_dependency", "true"))
                .isPositive();
        Long exerciseRun = owner.queryForObject(
                "SELECT min(id) FROM core.parsing_run WHERE material_id = " + THE_FIRST_MATERIAL, Long.class);
        Long prerequisite = owner.queryForObject(
                "SELECT min(id) FROM core.exercise WHERE parsing_run_id = ?", Long.class, exerciseRun);
        Long laterRunOfTheSameDocument = anAddedRun();
        Long runOfAnotherDocument =
                owner.queryForObject(runOf(THE_LAST_MATERIAL, "'completed'", "'{}'") + " RETURNING id", Long.class);

        for (Long run : List.of(laterRunOfTheSameDocument, runOfAnotherDocument)) {
            Long dependent = owner.queryForObject(
                    """
                    INSERT INTO core.exercise (parsing_run_id, status, instruction_text, source_page, public_code)
                    VALUES (?, 'draft', 'Use the words from Exercise 3.', 1, ?)
                    RETURNING id
                    """, Long.class, run, run.equals(laterRunOfTheSameDocument) ? "PRSTBXDEP2" : "PRSTBXDEP3");
            // Named with either run, the dependency misses one of its two exercises.
            assertRejected(
                    dependency(dependent, prerequisite, exerciseRun), "fk_exercise_dependency__dependent_exercise");
            assertRejected(dependency(dependent, prerequisite, run), "fk_exercise_dependency__prerequisite_exercise");
        }
    }

    @Test
    void aMaterialKeepsTheMomentItsRightsWereConfirmedAndTheMaterialsThatExistedGotTheirUploadTime() {
        assertThat(rowsWhere("core.material", "rights_confirmed_at = uploaded_at"))
                .isEqualTo(5);
        assertRejected(
                "UPDATE core.material SET rights_confirmed_at = NULL WHERE id = " + THE_FIRST_MATERIAL,
                "rights_confirmed_at");
    }

    @Test
    void theApplicationWritesTheSupportingMaterialsAndTheReadingRoleOnlyReadsThem() {
        for (String table : List.of("core.support_material", "core.exercise_support_material")) {
            for (String action : List.of("SELECT", "INSERT", "UPDATE", "DELETE")) {
                assertThat(mayDo("ilp_write", table, action))
                        .as(table + " " + action)
                        .isTrue();
                assertThat(mayDo("ilp_read", table, action))
                        .as(table + " " + action)
                        .isEqualTo(action.equals("SELECT"));
            }
        }
    }

    private static String runOf(String material, String outcome, String pages) {
        // A run with an outcome has finished; one without has not.
        String finishedAt = outcome.equals("NULL") ? "NULL" : ADDED_RUNS_START + " + interval '1 minute'";
        return """
                INSERT INTO core.parsing_run (material_id, started_at, finished_at, outcome, pages_without_text)
                VALUES (%s, %s, %s, %s, %s)
                """.formatted(material, ADDED_RUNS_START, finishedAt, outcome, pages);
    }

    private static void addRun(String material, String outcome, String pages) {
        owner.update(runOf(material, outcome, pages));
    }

    private static Integer addedRunsOf(String material) {
        return owner.queryForObject(
                "SELECT count(*) FROM core.parsing_run WHERE material_id = " + material + " AND started_at >= "
                        + ADDED_RUNS_START,
                Integer.class);
    }

    private static Long anAddedRun() {
        return owner.queryForObject(runOf(THE_FIRST_MATERIAL, "'completed'", "'{}'") + " RETURNING id", Long.class);
    }

    private static String support(
            Long run, String kind, String origin, String title, String text, String address, String page) {
        return """
                INSERT INTO core.support_material (parsing_run_id, kind, origin, title, content_text, address,
                                                   source_page)
                VALUES (%s, %s, %s, %s, %s, %s, %s)
                """.formatted(run, kind, origin, title, text, address, page);
    }

    private static String dependency(Long dependent, Long prerequisite, Long run) {
        return "INSERT INTO core.exercise_dependency (dependent_exercise_id, prerequisite_exercise_id, parsing_run_id)"
                + " VALUES (%s, %s, %s)".formatted(dependent, prerequisite, run);
    }

    private static String link(Long exercise, Long support, Long run) {
        return "INSERT INTO core.exercise_support_material (exercise_id, support_material_id, parsing_run_id)"
                + " VALUES (%s, %s, %s)".formatted(exercise, support, run);
    }

    private static Integer supportsOf(Long run) {
        return rowsWhere("core.support_material", "parsing_run_id = " + run);
    }

    private static Integer rowsWhere(String table, String condition) {
        return owner.queryForObject("SELECT count(*) FROM " + table + " WHERE " + condition, Integer.class);
    }

    private static Boolean mayDo(String role, String table, String action) {
        return owner.queryForObject("SELECT has_table_privilege(?, ?, ?)", Boolean.class, role, table, action);
    }

    private static List<String> publicCodesOf(String table) {
        return owner.queryForList("SELECT public_code FROM core." + table, String.class);
    }

    private boolean hasTheForm(String code) {
        return code.matches(FORM_OF_A_PUBLIC_CODE);
    }

    // The statements of the rollback as the migration file writes them, so the test runs the text Liquibase would run.
    private static List<String> rollbackOf(String changeSet) throws IOException {
        List<String> statements = new ArrayList<>();
        boolean inside = false;
        for (String line : new ClassPathResource(MIGRATION)
                .getContentAsString(StandardCharsets.UTF_8)
                .lines()
                .toList()) {
            if (line.startsWith("--changeset")) {
                inside = line.startsWith("--changeset samitava:" + changeSet + " ")
                        || line.equals("--changeset samitava:" + changeSet);
            } else if (inside && line.startsWith("--rollback ")) {
                statements.add(line.substring("--rollback ".length()));
            }
        }
        return statements;
    }

    // The change is undone at once: the database stays as the test found it.
    private static void assertAccepted(String statement) {
        try (Connection connection = owner.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try (Statement change = connection.createStatement()) {
                assertThat(change.executeUpdate(statement)).isEqualTo(1);
            } finally {
                connection.rollback();
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void assertRejected(String statement, String nameInTheRefusal) {
        assertThatThrownBy(() -> owner.update(statement))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(nameInTheRefusal);
    }
}
