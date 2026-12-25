package io.github.samitovaekaterina.ilp.common.log;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

class EventLogTest {

    private final EventLog events = EventLog.of(EventLogTest.class);

    @Test
    void anEventIsWrittenAtTheInfoLevelWithTheNumberOfTheUser() {
        try (CapturedLog log = CapturedLog.of(EventLogTest.class)) {
            events.event("sign-in", 42L);

            assertThat(log.lines()).containsExactly("INFO sign-in: user 42");
            assertThat(log.fieldsOf(0)).containsExactly("event.action=sign-in", "event.outcome=success", "user.id=42");
        }
    }

    @Test
    void aRefusalIsWrittenAtTheWarnLevelWithItsNameAndTheNumberOfTheUser() {
        try (CapturedLog log = CapturedLog.of(EventLogTest.class)) {
            events.refusal("sign-in", ErrorCode.INVALID_CREDENTIALS, 42L);

            assertThat(log.lines()).containsExactly("WARN sign-in refused: auth.invalid-credentials, user 42");
            assertThat(log.fieldsOf(0))
                    .containsExactly(
                            "event.action=sign-in",
                            "event.outcome=failure",
                            "event.reason=auth.invalid-credentials",
                            "user.id=42");
        }
    }

    @Test
    void aFailureOfTheServerIsWrittenAtTheErrorLevelWithTheNamedValueAndTheCause() {
        try (CapturedLog log = CapturedLog.of(EventLogTest.class)) {
            events.failure("orphan-file", "file.path", "materials/1.pdf", new IllegalStateException("no answer"));

            assertThat(log.lines()).containsExactly("ERROR orphan-file failed: file.path materials/1.pdf");
            assertThat(log.fieldsOf(0))
                    .containsExactly("event.action=orphan-file", "event.outcome=failure", "file.path=materials/1.pdf");
            assertThat(log.causes()).containsExactly("no answer");
        }
    }

    @Test
    void aRefusalThatConcernsNoAccountHasNoUserAtAll() {
        try (CapturedLog log = CapturedLog.of(EventLogTest.class)) {
            events.refusal("sign-in", ErrorCode.TOO_MANY_ATTEMPTS, null);

            assertThat(log.lines()).containsExactly("WARN sign-in refused: auth.too-many-attempts");
            assertThat(log.fieldsOf(0))
                    .containsExactly(
                            "event.action=sign-in", "event.outcome=failure", "event.reason=auth.too-many-attempts");
        }
    }
}
