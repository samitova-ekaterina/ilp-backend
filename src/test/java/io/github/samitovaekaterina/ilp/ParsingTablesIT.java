package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
            // The capital letter O and the digit 1 are not in the alphabet; eight characters are a code of an
            // invitation.
            for (String code : List.of("K7WQM2XR1O", "K7WQM2XR", "k7wqm2xr23")) {
                assertRejected(
                        "UPDATE core.%1$s SET public_code = '%2$s' WHERE id = (SELECT min(id) FROM core.%1$s)"
                                .formatted(table, code),
                        "ck_" + table + "__public_code");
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

    private static void assertRejected(String statement, String nameInTheRefusal) {
        assertThatThrownBy(() -> owner.update(statement))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(nameInTheRefusal);
    }
}
