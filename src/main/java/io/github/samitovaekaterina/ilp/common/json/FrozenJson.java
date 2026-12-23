package io.github.samitovaekaterina.ilp.common.json;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Copies a JSON value so that nobody can change the copy at any depth. */
public final class FrozenJson {

    private FrozenJson() {}

    /** Gives a copy that cannot be changed. Null gives null. A key without a value stays in the copy. */
    public static Map<String, Object> copyOf(Map<String, Object> object) {
        return object == null ? null : copyOfObject(object);
    }

    private static Map<String, Object> copyOfObject(Map<?, ?> object) {
        Map<String, Object> copy = new LinkedHashMap<>();
        object.forEach((key, value) -> copy.put((String) key, copyOfValue(value)));
        return Collections.unmodifiableMap(copy);
    }

    private static Object copyOfValue(Object value) {
        return switch (value) {
            case Map<?, ?> object -> copyOfObject(object);
            case List<?> list -> {
                // List.copyOf would refuse null, and null is a value of JSON.
                List<Object> copy = new ArrayList<>();
                list.forEach(item -> copy.add(copyOfValue(item)));
                yield Collections.unmodifiableList(copy);
            }
            // The rest of JSON cannot be changed: texts, numbers, true, false and null.
            case String text -> text;
            case Number number -> number;
            case Boolean bool -> bool;
            case null -> null;
            default -> throw new IllegalArgumentException("Not a value of JSON: " + value.getClass());
        };
    }
}
