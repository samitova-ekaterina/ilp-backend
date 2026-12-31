package io.github.samitovaekaterina.ilp.materials.service;

import java.util.List;
import java.util.Optional;

/** The order of the library by the level, up or down, as the parameter sort names it. */
enum LevelOrder {
    ASCENDING,
    DESCENDING;

    /**
     * Reads the values of the parameter sort as they were typed. Without the parameter the levels go up. Empty for
     * anything but one value that is level,asc or level,desc letter for letter.
     */
    static Optional<LevelOrder> of(List<String> values) {
        if (values == null) {
            return Optional.of(ASCENDING);
        }
        if (values.size() != 1) {
            return Optional.empty();
        }
        String value = values.getFirst();
        if ("level,asc".equals(value)) {
            return Optional.of(ASCENDING);
        }
        return "level,desc".equals(value) ? Optional.of(DESCENDING) : Optional.empty();
    }
}
