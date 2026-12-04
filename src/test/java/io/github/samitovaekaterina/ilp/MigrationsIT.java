package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import liquibase.Liquibase;
import liquibase.exception.LiquibaseException;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;

@Tag("integration")
class MigrationsIT {

    private static final String CHANGELOG = "classpath:db/changelog/db.changelog-master.yaml";
    private static final String MIGRATION_FILES = "classpath:db/changelog/migrations/*.sql";

    // Rollbacks are checked from this migration on: the first one whose rollback restores a procedure.
    private static final String FIRST_ROLLED_BACK = "0048";
    private static final String THE_FIRST = "0001";

    private static final String WITH_TEST_DATA = "";

    // The way the working database is built: the change sets with test data are left out.
    private static final String WITHOUT_TEST_DATA = "!test";

    private static final Path SAVED_STRUCTURE = Path.of("docs", "database", "schema.sql");
    private static final Path CURRENT_STRUCTURE = Path.of("build", "database", "schema.sql");

    private static DataSource owner;

    @BeforeAll
    static void applyAllMigrationsToAnEmptyDatabase() throws LiquibaseException {
        // Its own database: the other tests share one that already has the migrations.
        owner = TestDatabase.start().ownerDataSource();
        applyMigrations(owner, WITH_TEST_DATA);
    }

    @Test
    void everyChangeSetWrittenInTheMigrationFilesIsApplied() throws IOException {
        assertThat(appliedChangeSets(owner)).isEqualTo(changeSetsFrom(THE_FIRST, WITH_TEST_DATA));
    }

    @Test
    void aSecondRunAppliesNothing() throws LiquibaseException {
        List<Map<String, Object>> before = executionRecords();

        applyMigrations(owner, WITH_TEST_DATA);

        assertThat(executionRecords()).isEqualTo(before);
    }

    @Test
    void theMigrationsFrom0048OnRollBackAndApplyAgain() throws IOException, LiquibaseException {
        int all = changeSetsFrom(THE_FIRST, WITH_TEST_DATA);
        int rolledBack = changeSetsFrom(FIRST_ROLLED_BACK, WITH_TEST_DATA);
        List<String> withoutThem =
                DatabaseStructure.of(databaseWithTheFirstChangeSets(all - rolledBack, WITH_TEST_DATA));
        try {
            rollBackTheLastChangeSets(owner, rolledBack, WITH_TEST_DATA);

            assertThat(appliedChangeSets(owner)).isEqualTo(all - rolledBack);
            // Not the number of change sets alone: a rollback may remove too much or leave something behind.
            assertThat(DatabaseStructure.of(owner)).isNotEmpty().containsExactlyElementsOf(withoutThem);
        } finally {
            // The other tests of this class expect the database with every migration applied.
            applyMigrations(owner, WITH_TEST_DATA);
        }
        assertThat(appliedChangeSets(owner)).isEqualTo(all);
    }

    @Test
    void theSameMigrationsRollBackAndApplyAgainOnADatabaseWithoutTestData() throws IOException, LiquibaseException {
        int all = changeSetsFrom(THE_FIRST, WITHOUT_TEST_DATA);
        int rolledBack = changeSetsFrom(FIRST_ROLLED_BACK, WITHOUT_TEST_DATA);
        // Its own database: a rollback is needed on the working database, and that one has no test data.
        DataSource likeTheWorkingOne = TestDatabase.start().ownerDataSource();
        applyMigrations(likeTheWorkingOne, WITHOUT_TEST_DATA);
        List<String> withoutThem =
                DatabaseStructure.of(databaseWithTheFirstChangeSets(all - rolledBack, WITHOUT_TEST_DATA));

        rollBackTheLastChangeSets(likeTheWorkingOne, rolledBack, WITHOUT_TEST_DATA);

        assertThat(appliedChangeSets(likeTheWorkingOne)).isEqualTo(all - rolledBack);
        assertThat(DatabaseStructure.of(likeTheWorkingOne)).isNotEmpty().containsExactlyElementsOf(withoutThem);

        applyMigrations(likeTheWorkingOne, WITHOUT_TEST_DATA);

        assertThat(appliedChangeSets(likeTheWorkingOne)).isEqualTo(all);
    }

    @Test
    void theStructureMatchesTheSavedScript() throws IOException, LiquibaseException {
        // Its own database, built once from nothing: the saved script is the structure a new installation gets.
        TestDatabase fresh = TestDatabase.start();
        applyMigrations(fresh.ownerDataSource(), WITH_TEST_DATA);
        // Written on every run: after a migration that changes the structure this file is copied over the saved one.
        Files.createDirectories(CURRENT_STRUCTURE.getParent());
        Files.writeString(CURRENT_STRUCTURE, fresh.structureScript(), StandardCharsets.UTF_8);

        assertThat(CURRENT_STRUCTURE)
                .as(
                        "The structure differs from %s. If the change is intended, copy %s over it",
                        SAVED_STRUCTURE, CURRENT_STRUCTURE)
                .hasSameTextualContentAs(SAVED_STRUCTURE);
    }

    private static void applyMigrations(DataSource database, String contexts) throws LiquibaseException {
        run(new SpringLiquibase(), database, contexts);
    }

    private static void rollBackTheLastChangeSets(DataSource database, int count, String contexts)
            throws LiquibaseException {
        // The same preparation as for applying, so that Liquibase recognises the change sets it has applied.
        run(
                new SpringLiquibase() {
                    @Override
                    protected void performUpdate(Liquibase prepared) throws LiquibaseException {
                        prepared.rollback(count, getContexts());
                    }
                },
                database,
                contexts);
    }

    // One more database: the structure before these migrations can be seen only where they were never applied.
    private static DataSource databaseWithTheFirstChangeSets(int count, String contexts) throws LiquibaseException {
        DataSource database = TestDatabase.start().ownerDataSource();
        run(
                new SpringLiquibase() {
                    @Override
                    protected void performUpdate(Liquibase prepared) throws LiquibaseException {
                        // Liquibase counts only the change sets that fit the contexts.
                        prepared.update(count, getContexts());
                    }
                },
                database,
                contexts);
        return database;
    }

    private static void run(SpringLiquibase liquibase, DataSource database, String contexts) throws LiquibaseException {
        liquibase.setDataSource(database);
        liquibase.setChangeLog(CHANGELOG);
        // Set here and read back inside: a subclass of SpringLiquibase has a field of the same name.
        liquibase.setContexts(contexts);
        liquibase.setResourceLoader(new DefaultResourceLoader());
        liquibase.afterPropertiesSet();
    }

    private static int appliedChangeSets(DataSource database) {
        return new JdbcTemplate(database).queryForObject("SELECT count(*) FROM databasechangelog", Integer.class);
    }

    // The whole record of every change set, not their number: a change set that runs again keeps its row.
    private static List<Map<String, Object>> executionRecords() {
        return new JdbcTemplate(owner)
                .queryForList(
                        "SELECT id, author, filename, dateexecuted, orderexecuted, exectype, md5sum, deployment_id"
                                + " FROM databasechangelog ORDER BY orderexecuted, id");
    }

    private static int changeSetsIn(Resource file, String contexts) throws IOException {
        return (int) file.getContentAsString(StandardCharsets.UTF_8)
                .lines()
                .filter(line -> line.startsWith("--changeset"))
                // The only context written in the migrations marks test data.
                .filter(line -> contexts.equals(WITH_TEST_DATA) || !line.contains("context:test"))
                .count();
    }

    private static int changeSetsFrom(String firstMigration, String contexts) throws IOException {
        int count = 0;
        for (Resource file : migrationFiles()) {
            // The file names start with the number of the migration, so a later migration has a greater name.
            if (file.getFilename().compareTo(firstMigration) >= 0) {
                count += changeSetsIn(file, contexts);
            }
        }
        return count;
    }

    private static Resource[] migrationFiles() throws IOException {
        return new PathMatchingResourcePatternResolver().getResources(MIGRATION_FILES);
    }
}
