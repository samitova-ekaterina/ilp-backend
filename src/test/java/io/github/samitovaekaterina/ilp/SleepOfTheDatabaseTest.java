package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import io.github.samitovaekaterina.ilp.users.service.AttemptCounter;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.Scheduled;

// Reads application.yaml with the profile of the hosting platform, see render.yaml; no database is started.
class SleepOfTheDatabaseTest {

    private static final Duration FALLS_ASLEEP_AFTER = Duration.ofMinutes(5);

    private final ApplicationContextRunner application = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class))
            .withPropertyValues(
                    "spring.profiles.active=json-logs",
                    "ILP_DB_URL=jdbc:postgresql://localhost/ilp",
                    "ILP_APP_PASSWORD=not-used");

    @Test
    void withoutRequestsNoConnectionIsKeptOrChecked() {
        application.run(context -> {
            HikariDataSource connections = context.getBean(HikariDataSource.class);
            assertThat(connections.getMinimumIdle()).isZero();
            assertThat(connections.getKeepaliveTime()).isZero();
        });
    }

    @Test
    void anUnusedConnectionIsClosedBeforeTheDatabaseFallsAsleep() {
        application.run(context -> {
            Duration kept =
                    Duration.ofMillis(context.getBean(HikariDataSource.class).getIdleTimeout());
            // Ten seconds are the least the pool takes: below that it uses ten minutes instead.
            assertThat(kept).isBetween(Duration.ofSeconds(10), FALLS_ASLEEP_AFTER.minusMinutes(1));
        });
    }

    // Both at the same minute of the hour: one wake-up serves both.
    @ParameterizedTest
    @ValueSource(strings = {"spring.session.jdbc.cleanup-cron", "ilp.security.failed-attempts.cleanup-cron"})
    void aCleanUpRunsOnceAnHourAtItsBeginning(String setting) {
        application.run(context ->
                assertThat(context.getEnvironment().getProperty(setting)).isEqualTo("0 0 * * * *"));
    }

    @Test
    void theCleanUpOfFailedSignInsTakesItsScheduleFromTheSetting() throws NoSuchMethodException {
        Scheduled schedule = AttemptCounter.class.getMethod("forgetOld").getAnnotation(Scheduled.class);
        assertThat(schedule.cron()).isEqualTo("${ilp.security.failed-attempts.cleanup-cron}");
    }
}
