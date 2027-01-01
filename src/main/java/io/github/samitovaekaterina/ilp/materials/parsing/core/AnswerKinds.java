package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfColour;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfFilledRectangle;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfPage;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfRect;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Tells what kind of answers the key gives to an exercise. */
final class AnswerKinds {

    // A letter alone or with a sign after it: c, b. writes, c, f, h.
    private static final Pattern LETTER = Pattern.compile("([A-Za-z])(?:[.,)].*)?");

    // The parts of a colour of a mark differ by more than this, and those of a shade of grey do not.
    private static final int COLOURED = 60;

    private final Map<Integer, List<PdfRect>> marks = new HashMap<>();
    private final BooleanSupplier timeIsLeft;

    AnswerKinds(PdfDocument document, BooleanSupplier timeIsLeft) {
        this.timeIsLeft = timeIsLeft;
        for (PdfPage page : document.pages()) {
            List<PdfRect> ofThePage = page.filledRectangles().stream()
                    .filter(filled -> isColoured(filled.colour()))
                    .map(PdfFilledRectangle::place)
                    .toList();
            if (!ofThePage.isEmpty()) {
                marks.put(page.number(), ofThePage);
            }
        }
    }

    // The kind of most of the answers, so that one mistake of the key does not change that of the exercise.
    AnswerKind kindOf(ExerciseBody body, KeyPart key) {
        Map<Integer, ExerciseItem> items = new HashMap<>();
        body.items().forEach(item -> items.put(item.number(), item));
        Set<String> common =
                body.commonOptions().stream().map(PhraseMatcher::normalized).collect(Collectors.toSet());
        Map<AnswerKind, Integer> kinds = new EnumMap<>(AnswerKind.class);
        for (ExerciseAnswer answer : key.answers()) {
            ParsingTimeExceededException.throwUnless(timeIsLeft);
            ExerciseItem item = items.get(answer.number());
            if (item != null) {
                int options = (item.options().isEmpty() ? body.commonOptions() : item.options()).size();
                kinds.merge(kindOf(item, options, common, answer), 1, Integer::sum);
            }
        }
        int most = kinds.values().stream().max(Integer::compare).orElse(0);
        List<AnswerKind> mostFrequent =
                kinds.keySet().stream().filter(kind -> kinds.get(kind) == most).toList();
        if (mostFrequent.isEmpty()) {
            return AnswerKind.NO_KEY;
        }
        return mostFrequent.size() == 1 ? mostFrequent.getFirst() : AnswerKind.UNKNOWN;
    }

    private AnswerKind kindOf(ExerciseItem item, int options, Set<String> common, ExerciseAnswer answer) {
        if (namesAnOption(answer.text(), options)) {
            return AnswerKind.OPTION_LABEL;
        }
        if (isAPair(answer.text(), common)) {
            return AnswerKind.PAIRS;
        }
        String itemWords = PhraseMatcher.normalized(item.text());
        String answerWords = PhraseMatcher.normalized(answer.text());
        if (answerWords.startsWith(itemWords + " ") && isMarked(answer)) {
            return AnswerKind.FRAGMENT_AND_CORRECTION;
        }
        if (item.hasAGap()) {
            return AnswerKind.WORD_PER_GAP;
        }
        return standsOnceIn(answerWords, itemWords) ? AnswerKind.MARKED_FRAGMENTS : AnswerKind.SENTENCE_PER_ITEM;
    }

    private static boolean namesAnOption(String answer, int options) {
        Matcher letter = LETTER.matcher(answer);
        return letter.matches() && Character.toLowerCase(letter.group(1).charAt(0)) - 'a' < options;
    }

    private static boolean isAPair(String answer, Set<String> common) {
        int sign = answer.indexOf('=');
        String right = PhraseMatcher.normalized(answer.substring(sign + 1));
        return sign >= 0 && common.contains(right);
    }

    // The words of the answer are found in the text in their order, and in one way only.
    private boolean standsOnceIn(String answer, String text) {
        String[] words = answer.split(" ");
        // How many ways there are to find the first words of the answer, counted up to two.
        int[] ways = new int[words.length + 1];
        ways[0] = 1;
        for (String word : text.split(" ")) {
            ParsingTimeExceededException.throwUnless(timeIsLeft);
            for (int known = words.length; known > 0; known--) {
                if (words[known - 1].equals(word)) {
                    ways[known] = Math.min(2, ways[known] + ways[known - 1]);
                }
            }
        }
        return !answer.isEmpty() && ways[words.length] == 1;
    }

    private boolean isMarked(ExerciseAnswer answer) {
        for (PageLine line : answer.lines()) {
            List<PdfRect> ofThePage = marks.getOrDefault(line.page(), List.of());
            for (PdfWord word : line.line().words()) {
                ParsingTimeExceededException.throwUnless(timeIsLeft);
                PdfRect place = word.place();
                float x = place.left() + place.width() / 2;
                float y = place.top() + place.height() / 2;
                if (ofThePage.stream().anyMatch(mark -> ExerciseBlocks.holds(mark, x, y))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isColoured(PdfColour colour) {
        if (colour == null) {
            return false;
        }
        int most = Math.max(colour.red(), Math.max(colour.green(), colour.blue()));
        int least = Math.min(colour.red(), Math.min(colour.green(), colour.blue()));
        return most - least > COLOURED;
    }
}
