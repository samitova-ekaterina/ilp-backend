package io.github.samitovaekaterina.ilp.common.security;

import java.util.List;

/** The only list of the paths a learner alone may use, with any method. */
public final class LearnerAddresses {

    // With everything under it: a new address of an attempt is closed to others from the start.
    private static final List<String> PATHS = List.of("/api/v1/attempts/**");

    private LearnerAddresses() {}

    public static List<String> paths() {
        return PATHS;
    }
}
