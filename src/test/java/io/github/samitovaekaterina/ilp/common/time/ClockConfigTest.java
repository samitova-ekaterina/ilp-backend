package io.github.samitovaekaterina.ilp.common.time;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;

class ClockConfigTest {

    private final Clock clock = new ClockConfig().clock();

    @Test
    void theCommonClockShowsUniversalTime() {
        assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);
    }

    @Test
    void theCommonClockShowsTheCurrentMoment() {
        assertThat(clock.instant()).isCloseTo(Instant.now(), within(1, ChronoUnit.SECONDS));
    }

    @Test
    void theCommonClockCountsInMicroseconds() {
        // Many readings: a single one could end with three zeros by chance.
        for (int reading = 0; reading < 100; reading++) {
            assertThat(clock.instant().getNano() % 1_000).isZero();
        }
    }
}
