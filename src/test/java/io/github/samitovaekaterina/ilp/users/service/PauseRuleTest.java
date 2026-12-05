package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class PauseRuleTest {

    @Test
    void theFirstTwoFailuresBringNoPause() {
        assertThat(PauseRule.after(0)).isEqualTo(Duration.ZERO);
        assertThat(PauseRule.after(1)).isEqualTo(Duration.ZERO);
        assertThat(PauseRule.after(2)).isEqualTo(Duration.ZERO);
    }

    @Test
    void theThirdFailureBringsAMinute() {
        assertThat(PauseRule.after(3)).isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void everyNextFailureDoublesThePause() {
        assertThat(PauseRule.after(4)).isEqualTo(Duration.ofMinutes(2));
        assertThat(PauseRule.after(5)).isEqualTo(Duration.ofMinutes(4));
        assertThat(PauseRule.after(6)).isEqualTo(Duration.ofMinutes(8));
    }

    @Test
    void thePauseStopsGrowingAtAQuarterOfAnHour() {
        assertThat(PauseRule.after(7)).isEqualTo(Duration.ofMinutes(15));
        assertThat(PauseRule.after(8)).isEqualTo(Duration.ofMinutes(15));
        assertThat(PauseRule.after(Integer.MAX_VALUE)).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void theNumberOfDoublingsInTheRuleIsTheOneThatReachesTheLongestPause() {
        int failuresForTheLongestPause =
                PauseRule.FAILURES_BEFORE_THE_FIRST_PAUSE + PauseRule.DOUBLINGS_TO_THE_LONGEST_PAUSE;

        // Whoever changes one of the three numbers of the rule is told here to change the others with it.
        assertThat(PauseRule.after(failuresForTheLongestPause)).isEqualTo(PauseRule.LONGEST_PAUSE);
        assertThat(PauseRule.after(failuresForTheLongestPause - 1)).isLessThan(PauseRule.LONGEST_PAUSE);
    }
}
