package io.github.samitovaekaterina.ilp.reference.service;

import static io.github.samitovaekaterina.ilp.reference.TestPolicyVersions.policyVersion;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.reference.model.PolicyVersion;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PolicyVersionServiceTest {

    private static final Clock LAST_EVENING_OF_2026 =
            Clock.fixed(Instant.parse("2026-12-31T23:30:00Z"), ZoneOffset.UTC);

    @Test
    void theVersionInForceOnTheDayOfTheClockIsReturned() {
        PolicyVersion version = policyVersion("1.0", LocalDate.of(2026, 11, 16), "The text of the policy.");
        List<LocalDate> askedDays = new ArrayList<>();
        PolicyVersionService service = new PolicyVersionService(
                day -> {
                    askedDays.add(day);
                    return Optional.of(version);
                },
                LAST_EVENING_OF_2026);

        PolicyVersion current = service.findCurrent();

        assertThat(current).isSameAs(version);
        assertThat(askedDays).containsExactly(LocalDate.of(2026, 12, 31));
    }

    @Test
    void anotherModuleGetsTheRowNumberAndTheVersionNumberOfTheCurrentPolicy() {
        PolicyVersionService service =
                new PolicyVersionService(day -> Optional.of(policyVersion(5, "1.0")), LAST_EVENING_OF_2026);

        assertThat(service.findCurrentInfo()).isEqualTo(new PolicyInfo(5L, "1.0"));
    }

    @Test
    void aDatabaseWithoutAVersionInForceIsAFaultOfTheServer() {
        PolicyVersionService service = new PolicyVersionService(day -> Optional.empty(), LAST_EVENING_OF_2026);

        assertThatThrownBy(service::findCurrent)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No policy version is in force");
    }
}
