package io.github.samitovaekaterina.ilp;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.github.samitovaekaterina.ilp.mail.TestMailConfiguration;
import io.github.samitovaekaterina.ilp.users.TestLeakedPasswordConfiguration;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

/** The parent of every test that needs the assembled application and a real PostgreSQL. */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
// The limits of an upload and the pause are named here: a developer may have others in the variables of the computer.
@TestPropertySource(
        properties = {
            "ilp.materials.upload.max-file-size=50MB",
            "ilp.materials.upload.max-pages=30",
            "ilp.materials.poll-after-seconds=3"
        })
@Import({TestMailConfiguration.class, TestLeakedPasswordConfiguration.class})
public abstract class IntegrationTestBase {

    private static TestDatabase database;
    private static String applicationPassword;
    private static DataSource ownerConnections;
    private static Path storageFolder;

    @DynamicPropertySource
    static void connectToTheContainer(DynamicPropertyRegistry registry) {
        TestDatabase started = database();
        registry.add("spring.datasource.url", started::jdbcUrl);
        registry.add("spring.datasource.password", () -> applicationPassword);
        registry.add("spring.liquibase.password", started::ownerPassword);
        // Without the address of the front end the letters with a link would not be written at all.
        registry.add("ilp.links.screen-address", () -> "https://ilp.test");
        // Even when a developer has the variables of a real storage set, the tests keep their files on this computer.
        registry.add("ilp.storage.kind", () -> "disk");
        registry.add("ilp.storage.disk.folder", () -> storageFolder().toString());
        // The same with the variables of the real server: the tests send no metrics anywhere.
        registry.add("management.otlp.metrics.export.enabled", () -> "false");
    }

    /** For a test that prepares reference data: the account of the application may not change it. */
    protected static JdbcTemplate asOwner() {
        return new JdbcTemplate(ownerConnections());
    }

    // One pool for the whole run: with a new connection for every statement Windows may run out of free ports.
    private static synchronized DataSource ownerConnections() {
        if (ownerConnections == null) {
            HikariConfig pool = new HikariConfig();
            pool.setDataSource(database().ownerDataSource());
            pool.setMinimumIdle(0);
            ownerConnections = new HikariDataSource(pool);
        }
        return ownerConnections;
    }

    // One database for the whole run: starting PostgreSQL for every test class would take most of the time.
    private static synchronized TestDatabase database() {
        if (database == null) {
            database = TestDatabase.start();
            applicationPassword = database.createApplicationAccount();
        }
        return database;
    }

    // A new folder for every run, inside the build folder: a clean build deletes it with everything else.
    private static synchronized Path storageFolder() {
        if (storageFolder == null) {
            try {
                Path parent = Files.createDirectories(Path.of("build", "tmp", "stored-files"));
                storageFolder = Files.createTempDirectory(parent, "run-").toAbsolutePath();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return storageFolder;
    }
}
