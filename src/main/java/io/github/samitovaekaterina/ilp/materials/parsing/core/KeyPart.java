package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;

/** What the answer key says under the name of one exercise. */
record KeyPart(
        String number, String title, int page, AnswerKind kind, List<ExerciseAnswer> answers, List<String> unread) {

    // The kind is known when the exercise is. Unread is the text that no number names and the answers that cannot be
    // told from each other.
    KeyPart {
        answers = List.copyOf(answers);
        unread = List.copyOf(unread);
    }

    // The part of an exercise that the key does not name.
    static KeyPart none() {
        return new KeyPart("", "", 0, AnswerKind.NO_KEY, List.of(), List.of());
    }

    KeyPart of(AnswerKind kindOfTheAnswers) {
        return new KeyPart(number, title, page, kindOfTheAnswers, answers, unread);
    }

    boolean isNone() {
        return page == 0;
    }
}
