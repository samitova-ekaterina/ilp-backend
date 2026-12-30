package io.github.samitovaekaterina.ilp.materials.service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The order of the library by the level, up or down, as the parameter sort names it. */
enum LevelOrder {
    ASCENDING,
    DESCENDING;

    private static final String PROPERTY = "level";

    /**
     * Reads the values of the parameter sort. Without the parameter the levels go up. Empty for anything but one value
     * of the forms level, level,asc and level,desc. Only the direction is read in any case, as Spring reads it.
     */
    static Optional<LevelOrder> of(List<String> values) {
        if (values == null) {
            return Optional.of(ASCENDING);
        }
        if (values.size() != 1 || values.getFirst() == null) {
            return Optional.empty();
        }
        String value = values.getFirst();
        if (value.equals(PROPERTY)) {
            return Optional.of(ASCENDING);
        }
        if (!value.startsWith(PROPERTY + ",")) {
            return Optional.empty();
        }
        return switch (value.substring(PROPERTY.length() + 1).toLowerCase(Locale.ROOT)) {
            case "asc" -> Optional.of(ASCENDING);
            case "desc" -> Optional.of(DESCENDING);
            default -> Optional.empty();
        };
    }
}
