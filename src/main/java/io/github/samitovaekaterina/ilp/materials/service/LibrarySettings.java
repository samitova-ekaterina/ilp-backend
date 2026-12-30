package io.github.samitovaekaterina.ilp.materials.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** How soon the front end asks again about a material that is still processed. */
@ConfigurationProperties("ilp.materials")
public record LibrarySettings(Integer pollAfterSeconds) {

    private static final String POLL_AFTER_SECONDS = "ilp.materials.poll-after-seconds";

    // A day: a longer pause is a mistake in the setting, not a wish.
    static final int LONGEST_PAUSE = 86_400;

    /** Checks that the pause is there and is from a second to a day. The application does not start without it. */
    public LibrarySettings {
        if (pollAfterSeconds == null) {
            throw new IllegalArgumentException("The setting " + POLL_AFTER_SECONDS + " is empty");
        }
        if (pollAfterSeconds < 1 || pollAfterSeconds > LONGEST_PAUSE) {
            throw new IllegalArgumentException(
                    "The setting " + POLL_AFTER_SECONDS + " must be from 1 to " + LONGEST_PAUSE);
        }
    }
}
