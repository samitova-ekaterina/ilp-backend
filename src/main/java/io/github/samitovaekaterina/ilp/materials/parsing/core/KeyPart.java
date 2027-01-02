package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.ArrayList;
import java.util.List;

/** What the answer key says under the name of one exercise. */
record KeyPart(
        String number, String title, int page, AnswerKind kind, List<ExerciseAnswer> answers, List<String> unread) {

    // Unread are answers that cannot be told apart, text without a number, and a title that holds one.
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

    KeyPart withUnread(String textBefore) {
        List<String> all = new ArrayList<>(List.of(textBefore));
        all.addAll(unread);
        return new KeyPart(number, title, page, kind, answers, all);
    }

    boolean isNone() {
        return page == 0;
    }
}
