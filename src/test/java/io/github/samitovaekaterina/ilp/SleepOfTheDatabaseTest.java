package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.support.CronExpression;

// Reads the settings from application.yaml; no database is started.
class SleepOfTheDatabaseTest {

    private static final Duration FALLS_ASLEEP_AFTER = Duration.ofMinutes(5);

    private final ApplicationContextRunner application = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class))
            .withPropertyValues("ILP_DB_URL=jdbc:postgresql://localhost/ilp", "ILP_APP_PASSWORD=not-used");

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

    @ParameterizedTest
    @ValueSource(strings = {"spring.session.jdbc.cleanup-cron", "ilp.security.failed-attempts.cleanup-cron"})
    void aCleanUpWakesTheDatabaseOnceAnHourAtMost(String setting) {
        application.run(context -> {
            CronExpression times = CronExpression.parse(context.getEnvironment().getRequiredProperty(setting));
            LocalDateTime first = times.next(LocalDateTime.of(2027, 1, 1, 0, 0));
            assertThat(times.next(first)).isAfterOrEqualTo(first.plusHours(1));
        });
    }
}
