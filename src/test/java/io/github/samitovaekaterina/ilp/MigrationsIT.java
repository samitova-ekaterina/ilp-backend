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

    private static final Path SAVED_STRUCTURE = Path.of("docs", "database", "schema.sql");
    private static final Path CURRENT_STRUCTURE = Path.of("build", "database", "schema.sql");

    private static DataSource owner;

    @BeforeAll
    static void applyAllMigrationsToAnEmptyDatabase() throws LiquibaseException {
        // Its own database: the other tests share one that already has the migrations.
        owner = TestDatabase.start().ownerDataSource();
        applyMigrations();
    }

    @Test
    void everyChangeSetWrittenInTheMigrationFilesIsApplied() throws IOException {
        assertThat(appliedChangeSets()).isEqualTo(changeSetsInTheFiles());
    }

    @Test
    void aSecondRunAppliesNothing() throws LiquibaseException {
        List<Map<String, Object>> before = executionRecords();

        applyMigrations();

        assertThat(executionRecords()).isEqualTo(before);
    }

    @Test
    void theMigrationsFrom0048OnRollBackAndApplyAgain() throws IOException, LiquibaseException {
        int all = changeSetsInTheFiles();
        int rolledBack = changeSetsFrom(FIRST_ROLLED_BACK);
        List<String> withoutThem = DatabaseStructure.of(databaseWithTheFirstChangeSets(all - rolledBack));
        try {
            rollBackTheLastChangeSets(rolledBack);

            assertThat(appliedChangeSets()).isEqualTo(all - rolledBack);
            // Not the number of change sets alone: a rollback may remove too much or leave something behind.
            assertThat(DatabaseStructure.of(owner)).isNotEmpty().containsExactlyElementsOf(withoutThem);
        } finally {
            // The other tests of this class expect the database with every migration applied.
            applyMigrations();
        }
        assertThat(appliedChangeSets()).isEqualTo(all);
    }

    @Test
    void theStructureMatchesTheSavedScript() throws IOException, LiquibaseException {
        // Its own database, built once from nothing: the saved script is the structure a new installation gets.
        TestDatabase fresh = TestDatabase.start();
        run(new SpringLiquibase(), fresh.ownerDataSource());
        // Written on every run: after a migration that changes the structure this file is copied over the saved one.
        Files.createDirectories(CURRENT_STRUCTURE.getParent());
        Files.writeString(CURRENT_STRUCTURE, fresh.structureScript(), StandardCharsets.UTF_8);

        assertThat(CURRENT_STRUCTURE)
                .as(
                        "The structure differs from %s. If the change is intended, copy %s over it",
                        SAVED_STRUCTURE, CURRENT_STRUCTURE)
                .hasSameTextualContentAs(SAVED_STRUCTURE);
    }

    private static void applyMigrations() throws LiquibaseException {
        run(new SpringLiquibase(), owner);
    }

    private static void rollBackTheLastChangeSets(int count) throws LiquibaseException {
        // The same preparation as for applying, so that Liquibase recognises the change sets it has applied.
        run(
                new SpringLiquibase() {
                    @Override
                    protected void performUpdate(Liquibase prepared) throws LiquibaseException {
                        prepared.rollback(count, "");
                    }
                },
                owner);
    }

    // One more database: the structure before these migrations can be seen only where they were never applied.
    private static DataSource databaseWithTheFirstChangeSets(int count) throws LiquibaseException {
        DataSource database = TestDatabase.start().ownerDataSource();
        run(
                new SpringLiquibase() {
                    @Override
                    protected void performUpdate(Liquibase prepared) throws LiquibaseException {
                        prepared.update(count, "");
                    }
                },
                database);
        return database;
    }

    private static void run(SpringLiquibase liquibase, DataSource database) throws LiquibaseException {
        liquibase.setDataSource(database);
        liquibase.setChangeLog(CHANGELOG);
        liquibase.setResourceLoader(new DefaultResourceLoader());
        liquibase.afterPropertiesSet();
    }

    private static int appliedChangeSets() {
        return new JdbcTemplate(owner).queryForObject("SELECT count(*) FROM databasechangelog", Integer.class);
    }

    // The whole record of every change set, not their number: a change set that runs again keeps its row.
    private static List<Map<String, Object>> executionRecords() {
        return new JdbcTemplate(owner)
                .queryForList(
                        "SELECT id, author, filename, dateexecuted, orderexecuted, exectype, md5sum, deployment_id"
                                + " FROM databasechangelog ORDER BY orderexecuted, id");
    }

    private static int changeSetsInTheFiles() throws IOException {
        int count = 0;
        for (Resource file : migrationFiles()) {
            count += changeSetsIn(file);
        }
        return count;
    }

    private static int changeSetsIn(Resource file) throws IOException {
        return (int) file.getContentAsString(StandardCharsets.UTF_8)
                .lines()
                .filter(line -> line.startsWith("--changeset"))
                .count();
    }

    private static int changeSetsFrom(String firstMigration) throws IOException {
        int count = 0;
        for (Resource file : migrationFiles()) {
            // The file names start with the number of the migration, so a later migration has a greater name.
            if (file.getFilename().compareTo(firstMigration) >= 0) {
                count += changeSetsIn(file);
            }
        }
        return count;
    }

    private static Resource[] migrationFiles() throws IOException {
        return new PathMatchingResourcePatternResolver().getResources(MIGRATION_FILES);
    }
}
