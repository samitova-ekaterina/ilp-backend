package io.github.samitovaekaterina.ilp.practice.service;

import io.github.samitovaekaterina.ilp.materials.service.StudyTask;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** Makes what a learner sees out of a task, without the right answers. */
final class TaskViews {

    /** The types of exercises that have a view, which are the only ones issued. */
    static final Set<String> SHOWN_TYPES = Set.of("gap_bank");

    private static final String ID = "id";

    private TaskViews() {}

    /** Tells whether a task has a gap to fill. An example has none, as its answer is shown. */
    static boolean hasPartsToCheck(Map<String, Object> body) {
        return objectsOf(body, "parts").anyMatch(part -> !isExample(part));
    }

    // Each field is named one by one: a new field of a body stays on the server until it is added here.
    static ShownTask of(StudyTask task) {
        return new ShownTask(
                task.exerciseCode(),
                task.typeCode(),
                task.instruction(),
                objectsOf(task.sharedBody(), "bank")
                        .map(word -> new BankWord(textOf(word.get(ID)), textOf(word.get("text"))))
                        .toList(),
                task.number(),
                task.text(),
                objectsOf(task.body(), "parts").map(TaskViews::shown).toList());
    }

    private static ShownPart shown(Map<?, ?> part) {
        return new ShownPart(
                textOf(part.get(ID)), placeOf(part.get("position")), isExample(part) ? firstAnswerOf(part) : null);
    }

    // Exactly or not at all: a number cut to a whole one of this size would point at another place.
    private static Integer placeOf(Object position) {
        if (!(position instanceof Number number)) {
            return null;
        }
        try {
            return new BigDecimal(number.toString()).intValueExact();
        } catch (ArithmeticException e) {
            return null;
        }
    }

    private static boolean isExample(Map<?, ?> part) {
        return Boolean.TRUE.equals(part.get("isExample"));
    }

    // The first answer is the one to show; the others are accepted besides it.
    private static String firstAnswerOf(Map<?, ?> part) {
        return part.get("key") instanceof List<?> key && !key.isEmpty() ? textOf(key.getFirst()) : null;
    }

    private static Stream<Map<?, ?>> objectsOf(Map<String, Object> body, String name) {
        return body != null && body.get(name) instanceof List<?> items
                ? items.stream().filter(Map.class::isInstance).map(item -> (Map<?, ?>) item)
                : Stream.empty();
    }

    private static String textOf(Object value) {
        return value instanceof String text ? text : null;
    }
}
