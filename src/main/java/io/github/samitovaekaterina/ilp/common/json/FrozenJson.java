package io.github.samitovaekaterina.ilp.common.json;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Copies a JSON value so that nobody can change the copy at any depth. */
public final class FrozenJson {

    // PostgreSQL writes a number out in full, and Jackson reads no longer one.
    private static final int MAX_DIGITS = 1000;

    private FrozenJson() {}

    /**
     * Gives a copy that cannot be changed. Null gives null. A key without a value stays in the copy. A number takes the
     * form in which it is read from a column. Refuses a number that is not finite or has more than 1000 digits. Refuses
     * the less usual classes of numbers, such as AtomicInteger. Refuses a key that is not a text.
     */
    public static Map<String, Object> copyOf(Map<String, Object> object) {
        return object == null ? null : copyOfObject(object);
    }

    /** Gives the same copy of a value that is never null, as in a column that is always filled. Refuses null. */
    public static Map<String, Object> copyOfRequired(Map<String, Object> object) {
        return copyOfObject(Objects.requireNonNull(object, "The value of a filled column is missing"));
    }

    private static Map<String, Object> copyOfObject(Map<?, ?> object) {
        Map<String, Object> copy = new LinkedHashMap<>();
        object.forEach((key, value) -> {
            if (!(key instanceof String name)) {
                throw new IllegalArgumentException("Not a key of JSON: it is not a text");
            }
            copy.put(name, copyOfValue(value));
        });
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
            // A text, true, false and null cannot be changed, so they need no copy.
            case String text -> text;
            case Number number -> copyOfNumber(number);
            case Boolean bool -> bool;
            case null -> null;
            default -> throw new IllegalArgumentException("Not a value of JSON: " + value.getClass());
        };
    }

    // The form of a number read from a column: else an object saved again would differ from its row by 5 and 5L, and
    // the row would be written once more.
    private static Number copyOfNumber(Number number) {
        BigDecimal given = exactly(number);
        // A zero is one digit, whatever its power of ten is: 0E+1000 is written out as 0.
        BigDecimal exact = given.signum() == 0 ? given.setScale(Math.max(0, given.scale())) : given;
        long wholeDigits = Math.max(0L, (long) exact.precision() - exact.scale());
        if (wholeDigits + Math.max(0, exact.scale()) > MAX_DIGITS) {
            throw new IllegalArgumentException("Not a number that can be read back: over " + MAX_DIGITS + " digits");
        }
        return exact.scale() > 0 ? exact : smallest(exact.toBigIntegerExact());
    }

    private static BigDecimal exactly(Number number) {
        // The exact class: AtomicInteger, or an heir of BigDecimal, is a number too, and its value can be changed.
        Class<?> kind = number.getClass();
        if (kind == BigDecimal.class) {
            return (BigDecimal) number;
        }
        if (kind == BigInteger.class) {
            return new BigDecimal((BigInteger) number);
        }
        if (kind == Integer.class || kind == Long.class || kind == Short.class || kind == Byte.class) {
            return BigDecimal.valueOf(number.longValue());
        }
        if ((kind == Double.class || kind == Float.class) && Double.isFinite(number.doubleValue())) {
            return new BigDecimal(number.toString());
        }
        throw new IllegalArgumentException("Not a number of JSON: " + kind);
    }

    private static Number smallest(BigInteger number) {
        if (number.bitLength() < Integer.SIZE) {
            return number.intValue();
        }
        return number.bitLength() < Long.SIZE ? number.longValue() : number;
    }
}
