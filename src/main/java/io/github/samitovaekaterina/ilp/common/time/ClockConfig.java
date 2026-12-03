package io.github.samitovaekaterina.ilp.common.time;

import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The one clock of the application: a class that needs the current moment takes it from here. */
@Configuration
public class ClockConfig {

    @Bean
    Clock clock() {
        // Microseconds: PostgreSQL keeps no more, so a moment read from the database equals the one written.
        return Clock.tick(Clock.systemUTC(), Duration.of(1, ChronoUnit.MICROS));
    }
}
