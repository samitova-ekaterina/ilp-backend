package io.github.samitovaekaterina.ilp.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class RefusalExceptionTest {

    @Test
    void aRefusalCarriesItsNameAndNoTimeToWaitWhenNoneIsGiven() {
        RefusalException refusal = new RefusalException(ErrorCode.EMAIL_TAKEN);

        assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.EMAIL_TAKEN);
        assertThat(refusal.getRetryAfter()).isNull();
        // The text for the log names the reason and nothing the person has typed.
        assertThat(refusal).hasMessage("user.email-taken");
    }

    @Test
    void aRefusalThatPassesWithTimeCarriesTheTimeToWait() {
        RefusalException refusal = new RefusalException(ErrorCode.TOO_MANY_ATTEMPTS, Duration.ofSeconds(60));

        assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
        assertThat(refusal.getRetryAfter()).isEqualTo(Duration.ofSeconds(60));
    }
}
