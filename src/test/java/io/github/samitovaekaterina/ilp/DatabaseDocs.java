package io.github.samitovaekaterina.ilp;

import ch.qos.logback.classic.Level;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import liquibase.exception.LiquibaseException;
import liquibase.integration.spring.SpringLiquibase;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.DefaultResourceLoader;
import org.testcontainers.containers.Container;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.utility.MountableFile;

/** The command databaseDocs: the drawings of the schema and the data dictionary from a database built by migrations. */
public final class DatabaseDocs {

    // Kept in Docker after the run: the next run builds nothing anew unless the folder of the program changed.
    private static final String IMAGE = "ilp-database-docs";

    private static final String DOCS_INSIDE = "/docs";

    // The program shares the network of the database container, so the database is on its own localhost.
    private static final String DATABASE = "host=localhost port=5432 dbname=ilp user=ilp_owner";

    // Held here: java.util.logging forgets a logger nobody refers to, and its level with it.
    private static final java.util.logging.Logger LIQUIBASE = java.util.logging.Logger.getLogger("liquibase");

    private DatabaseDocs() {}

    /** The arguments: the folder of the database documentation and the folder of the program. */
    public static void main(String[] args) {
        int status = 1;
        try {
            status = build(Path.of(args[0]), Path.of(args[1]));
        } catch (Exception e) {
            e.printStackTrace();
        }
        // The threads of the Docker client would keep the process alive after the work is done.
        System.exit(status);
    }

    private static int build(Path docs, Path program) throws LiquibaseException, IOException, InterruptedException {
        quietLibraries();
        TestDatabase database = TestDatabase.start();
        applyMigrationsWithTestData(database);
        ImageFromDockerfile image = new ImageFromDockerfile(IMAGE, false).withFileFromPath(".", program);
        try (GenericContainer<?> container = new GenericContainer<>(image)
                .withNetworkMode("container:" + database.containerId())
                .withEnv("PGPASSWORD", database.ownerPassword())
                .withCopyFileToContainer(MountableFile.forHostPath(docs), DOCS_INSIDE)
                .withCommand("sleep", "infinity")) {
            container.start();
            Container.ExecResult run = container.execInContainer(
                    "python3", "/app/database_docs.py", "--database", DATABASE, "--docs", DOCS_INSIDE);
            System.out.print(run.getStdout());
            System.out.print(run.getStderr());
            if (run.getExitCode() != 0) {
                System.out.println("The program refused (the line above); nothing is copied into " + docs);
                return run.getExitCode();
            }
            copyBackWhatChanged(container, docs);
            return 0;
        }
    }

    // As the documentation describes it: the counts of rows it quotes include the test data.
    private static void applyMigrationsWithTestData(TestDatabase database) throws LiquibaseException {
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(database.ownerDataSource());
        liquibase.setChangeLog("classpath:db/changelog/db.changelog-master.yaml");
        liquibase.setResourceLoader(new DefaultResourceLoader());
        liquibase.afterPropertiesSet();
    }

    // A file built the same is not touched: it keeps its line ends and its date.
    private static void copyBackWhatChanged(GenericContainer<?> container, Path docs)
            throws IOException, InterruptedException {
        List<String> files = container
                .execInContainer("find", DOCS_INSIDE, "-type", "f")
                .getStdout()
                .lines()
                .sorted()
                .toList();
        int copied = 0;
        for (String inside : files) {
            Path target = docs.resolve(inside.substring(DOCS_INSIDE.length() + 1));
            byte[] built = container.copyFileFromContainer(inside, InputStream::readAllBytes);
            if (!Files.exists(target) || !Arrays.equals(built, Files.readAllBytes(target))) {
                Files.createDirectories(target.getParent());
                Files.write(target, built);
                System.out.println("Copied into " + target);
                copied++;
            }
        }
        System.out.println(copied == 0 ? "Nothing changed in " + docs : "Files changed in " + docs + ": " + copied);
    }

    // Without a configuration of their own the libraries would print every step of Docker and Liquibase.
    private static void quietLibraries() {
        ((ch.qos.logback.classic.Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME))
                .setLevel(Level.WARN);
        LIQUIBASE.setLevel(java.util.logging.Level.WARNING);
    }
}
