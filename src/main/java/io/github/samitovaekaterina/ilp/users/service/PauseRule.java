package io.github.samitovaekaterina.ilp.users.service;

import java.time.Duration;

/** How long further attempts are refused after a number of failures in a row. */
public final class PauseRule {

    static final int FAILURES_BEFORE_THE_FIRST_PAUSE = 3;

    static final Duration FIRST_PAUSE = Duration.ofSeconds(60);

    static final Duration LONGEST_PAUSE = Duration.ofSeconds(900);

    // After this many doublings the first pause is over the longest one, so further doubling changes nothing.
    static final int DOUBLINGS_TO_THE_LONGEST_PAUSE = 4;

    private PauseRule() {}

    /**
     * Gives the pause after the given number of failures in a row. The number includes this failure. The first two
     * failures bring no pause and the third a minute. Every next one doubles the pause, up to the limit.
     */
    public static Duration after(int failuresInARow) {
        if (failuresInARow < FAILURES_BEFORE_THE_FIRST_PAUSE) {
            return Duration.ZERO;
        }
        int doublings = Math.min(failuresInARow - FAILURES_BEFORE_THE_FIRST_PAUSE, DOUBLINGS_TO_THE_LONGEST_PAUSE);
        long seconds = FIRST_PAUSE.toSeconds() << doublings;
        return Duration.ofSeconds(Math.min(seconds, LONGEST_PAUSE.toSeconds()));
    }
}
