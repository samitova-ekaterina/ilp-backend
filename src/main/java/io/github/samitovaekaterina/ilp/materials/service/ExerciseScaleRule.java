package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher;
import io.github.samitovaekaterina.ilp.materials.service.ExerciseForScales.Item;
import io.github.samitovaekaterina.ilp.reference.service.ScaleInfo;
import java.text.Normalizer;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Tells the scales an exercise trains from its type, its words and its key, without the database. */
public final class ExerciseScaleRule {

    static final String GRAMMAR = "grammar";

    // In this type the learner only marks words, so a grammatical word replaces vocabulary and is not added to it.
    static final String MARK_IN_TEXT = "mark_in_text";

    private static final Pattern IN_BRACKETS = Pattern.compile("\\(([^()]*)\\)");

    private static final Pattern ROMAN_NUMBER = Pattern.compile("[ivx]+");

    private ExerciseScaleRule() {}

    /**
     * Returns the scales of the exercise, never an empty set. A scale named in the title or the instruction wins, and
     * two named ones both stay. Otherwise the type gives the scales. Grammar is added when a construction is named or a
     * key gives a word in a changed form. Where words are only marked in the text, a named construction gives grammar
     * alone and the key is not read. Refuses a type that gives no scale.
     */
    public static Set<ScaleInfo> scalesOf(ExerciseForScales exercise, ScaleReference reference) {
        if (reference.ofType().isEmpty()) {
            throw new IllegalArgumentException("The type of the exercise gives no scale: " + exercise.typeCode());
        }
        // The title and the instruction are read apart: a phrase does not begin in one and end in the other.
        List<String> said = Stream.of(exercise.title(), exercise.instruction())
                .filter(Objects::nonNull)
                .toList();
        Set<ScaleInfo> named = phrasesIn(said, reference.words().namingAScale().keySet())
                .map(reference.words().namingAScale()::get)
                .collect(Collectors.toUnmodifiableSet());
        if (!named.isEmpty()) {
            return named;
        }
        boolean aConstructionIsNamed = phrasesIn(said, reference.words().namingAConstruction())
                .findAny()
                .isPresent();
        if (MARK_IN_TEXT.equals(exercise.typeCode())) {
            return aConstructionIsNamed ? Set.of(grammarOf(reference)) : reference.ofType();
        }
        if (!aConstructionIsNamed && !hasAChangedForm(exercise)) {
            return reference.ofType();
        }
        Set<ScaleInfo> scales = new HashSet<>(reference.ofType());
        scales.add(grammarOf(reference));
        return Set.copyOf(scales);
    }

    private static Stream<String> phrasesIn(List<String> texts, Collection<String> phrases) {
        PhraseMatcher matcher = new PhraseMatcher(phrases);
        return texts.stream().flatMap(text -> matcher.findIn(text).stream()).map(PhraseMatcher.Match::phrase);
    }

    private static ScaleInfo grammarOf(ScaleReference reference) {
        return reference.scales().stream()
                .filter(scale -> GRAMMAR.equals(scale.code()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("The scales have no grammar"));
    }

    // A language library is not used: a changed form is an answer that differs from the word bank or from the hint.
    private static boolean hasAChangedForm(ExerciseForScales exercise) {
        Set<String> bank = Set.copyOf(answersOf(exercise.wordBank()));
        return exercise.items().stream().anyMatch(item -> isNotFromTheBank(item, bank) || isNotFromTheHint(item));
    }

    private static boolean isNotFromTheBank(Item item, Set<String> bank) {
        return !bank.isEmpty()
                && placesOf(item).anyMatch(answers -> answers.stream().noneMatch(bank::contains));
    }

    /**
     * Tells whether the task has a hint in brackets and an answer not made of its words. An answer chosen from the
     * brackets, as big from (big / small), is made of them. Brackets without a word of two letters or more hint
     * nothing.
     */
    static boolean isNotFromTheHint(Item item) {
        Set<String> hinted = wordsInBrackets(item.text());
        return !hinted.isEmpty()
                && placesOf(item)
                        .anyMatch(answers -> answers.stream().noneMatch(answer -> hinted.containsAll(wordsOf(answer))));
    }

    // A place without an answer of the key tells nothing: a document may have no key at all.
    private static Stream<List<String>> placesOf(Item item) {
        return item.keys().stream().map(ExerciseScaleRule::answersOf).filter(answers -> !answers.isEmpty());
    }

    private static List<String> answersOf(List<String> given) {
        return given.stream()
                .map(PhraseMatcher::normalized)
                .filter(answer -> !answer.isEmpty())
                .toList();
    }

    private static Set<String> wordsInBrackets(String text) {
        Set<String> words = new HashSet<>();
        Matcher brackets = IN_BRACKETS.matcher(withPlainBrackets(text));
        while (brackets.find()) {
            List<String> inside = wordsOf(PhraseMatcher.normalized(brackets.group(1)));
            if (inside.stream().anyMatch(ExerciseScaleRule::isAWordOfAHint)) {
                words.addAll(inside);
            }
        }
        return words;
    }

    // A character whose NFKC form is a round bracket, as a full-width one, becomes it; nothing else changes.
    private static String withPlainBrackets(String text) {
        return text.codePoints()
                .mapToObj(Character::toString)
                .map(character -> {
                    String form = Normalizer.normalize(character, Normalizer.Form.NFKC);
                    return form.equals("(") || form.equals(")") ? form : character;
                })
                .collect(Collectors.joining());
    }

    // Brackets hint only with a word in them: (1), (b), (iv), (2a) and (1939-1945) number or explain.
    private static boolean isAWordOfAHint(String word) {
        return word.codePoints().filter(Character::isLetter).count() >= 2
                && word.codePoints().noneMatch(Character::isDigit)
                && !ROMAN_NUMBER.matcher(word).matches();
    }

    private static List<String> wordsOf(String normalized) {
        return normalized.isEmpty() ? List.of() : List.of(normalized.split(" "));
    }
}
