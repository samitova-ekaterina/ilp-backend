package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher;
import io.github.samitovaekaterina.ilp.materials.pdf.VisibleText;
import io.github.samitovaekaterina.ilp.materials.service.CorrectedBody.ChangedPart;
import io.github.samitovaekaterina.ilp.reference.service.BodySection;
import io.github.samitovaekaterina.ilp.reference.service.BodyValidator;
import io.github.samitovaekaterina.ilp.reference.service.InvalidBodyException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** The rule of corrected answers in an exercise whose gaps are filled from a bank of words. */
@Component
class BankAnswerRule {

    /** The type of exercises this rule is for. */
    static final String TYPE = "gap_bank";

    static final int LONGEST_ANSWER = 300;

    // Only a border for a body made by hand: no task of a textbook comes near them.
    static final int MOST_PARTS = 200;

    static final int MOST_ANSWERS = 100;

    private static final String PARTS = "parts";

    private static final String ID = "id";

    private static final String KEY = "key";

    private static final String IS_EXAMPLE = "isExample";

    private static final String MISSING = "missing";

    private static final String SIZE = "size";

    private static final String DUPLICATE = "duplicate";

    private final BodyValidator validator;

    BankAnswerRule(BodyValidator validator) {
        this.validator = validator;
    }

    /** Checks what needs no look at the task. Refuses a wrong request with all its faults in one answer. */
    static void checkTheForm(List<PartCorrection> parts) {
        if (parts.isEmpty()) {
            throw new InvalidInputException(List.of(new Violation(PARTS, MISSING)));
        }
        if (parts.size() > MOST_PARTS) {
            throw new InvalidInputException(List.of(new Violation(PARTS, SIZE)));
        }
        List<Violation> faults = new ArrayList<>();
        Set<String> named = new HashSet<>();
        for (int i = 0; i < parts.size(); i++) {
            PartCorrection part = parts.get(i);
            if (part == null) {
                faults.add(new Violation(PARTS + "[" + i + "]", MISSING));
            } else {
                if (part.id() == null) {
                    faults.add(new Violation(fieldOf(i, ID), MISSING));
                } else if (!named.add(part.id())) {
                    faults.add(new Violation(fieldOf(i, ID), DUPLICATE));
                }
                addFaultsOfTheKey(faults, fieldOf(i, KEY), part.key());
            }
        }
        refuse(faults);
    }

    /**
     * Gives the body with the corrected parts. A new answer takes the spelling of the bank. Expects a request checked
     * by the method above. Refuses an unknown part and a part left without an answer. Refuses an answer given twice and
     * a new one that is not in the bank. Checks each changed part against the schema. Names all faults in one answer.
     */
    CorrectedBody corrected(
            Map<String, Object> body,
            Map<String, Object> sharedBody,
            Map<String, Object> schema,
            List<PartCorrection> corrections) {
        List<Object> parts = partsOf(body);
        Bank bank = Bank.of(sharedBody);
        List<Violation> faults = new ArrayList<>();
        List<ChangedPart> changed = new ArrayList<>();
        for (int i = 0; i < corrections.size(); i++) {
            PartCorrection correction = corrections.get(i);
            int place = placeOf(parts, correction.id());
            if (place < 0) {
                faults.add(new Violation(fieldOf(i, ID), "unknown"));
                continue;
            }
            Map<String, Object> earlier = copyOf((Map<?, ?>) parts.get(place));
            List<String> faultsOfTheKey = new ArrayList<>();
            Map<String, Object> later = corrected(earlier, correction, bank, faultsOfTheKey);
            if (!faultsOfTheKey.isEmpty()) {
                int number = i;
                faultsOfTheKey.forEach(fault -> faults.add(new Violation(fieldOf(number, KEY), fault)));
            } else if (!later.equals(earlier)) {
                if (!fits(body, later, schema)) {
                    faults.add(new Violation(PARTS + "[" + i + "]", "invalid"));
                }
                parts.set(place, later);
                changed.add(new ChangedPart(correction.id(), answerOf(earlier)));
            }
        }
        refuse(faults);
        return new CorrectedBody(withParts(body, parts), changed, parts.stream().allMatch(BankAnswerRule::isAnswered));
    }

    private static void addFaultsOfTheKey(List<Violation> faults, String field, List<String> key) {
        if (key == null) {
            return;
        }
        if (key.isEmpty()) {
            faults.add(new Violation(field, MISSING));
        }
        if (key.stream().anyMatch(answer -> answer == null || !VisibleText.isVisible(answer))) {
            faults.add(new Violation(field, "not-blank"));
        }
        if (key.size() > MOST_ANSWERS) {
            faults.add(new Violation(field, SIZE));
        }
    }

    // A part that the correction leaves as it was is equal to the earlier one, and nothing is asked of it.
    private static Map<String, Object> corrected(
            Map<String, Object> earlier, PartCorrection correction, Bank bank, List<String> faults) {
        Map<String, Object> later = new LinkedHashMap<>(earlier);
        List<String> before = keyOf(earlier);
        if (correction.key() != null && !correction.key().equals(before)) {
            later.put(KEY, inTheSpellingOfTheBank(correction.key(), before, bank, faults));
        }
        if (correction.isExample() != null) {
            later.put(IS_EXAMPLE, correction.isExample());
        }
        if (faults.isEmpty() && !later.equals(earlier) && keyOf(later).isEmpty()) {
            faults.add(MISSING);
        }
        return later;
    }

    // An answer that parsing gave stays as it is, in the bank or not: only what the author adds is judged.
    private static List<String> inTheSpellingOfTheBank(
            List<String> key, List<String> before, Bank bank, List<String> faults) {
        List<String> spelled = new ArrayList<>();
        // A set: a fault is named once, whatever number of answers has it.
        Set<String> unknown = new LinkedHashSet<>();
        for (String answer : key) {
            boolean isTooLong = isTooLong(answer);
            String ofTheBank = before.contains(answer) ? answer : bank.spellingOf(answer, isTooLong);
            if (ofTheBank == null) {
                unknown.add(isTooLong ? SIZE : "not-in-bank");
            }
            spelled.add(ofTheBank == null ? answer : ofTheBank);
        }
        faults.addAll(unknown);
        if (!unknown.contains(SIZE) && hasANewTwin(spelled, before, bank)) {
            faults.add(DUPLICATE);
        }
        return spelled;
    }

    // In characters as a reader counts them, not in the units Java stores a string in.
    private static boolean isTooLong(String answer) {
        return answer.codePointCount(0, answer.length()) > LONGEST_ANSWER;
    }

    // Two answers of one form are no fault when both come from parsing or both are words of the bank: polish, Polish.
    private static boolean hasANewTwin(List<String> key, List<String> before, Bank bank) {
        Set<String> given = new HashSet<>();
        Map<String, List<String>> byForm = new HashMap<>();
        for (String answer : key) {
            if (!given.add(answer)) {
                return true;
            }
            String form = PhraseMatcher.normalized(answer);
            // Signs without a letter have no form to be equal in: they repeat only each other's text.
            List<String> twins =
                    form.isEmpty() ? new ArrayList<>() : byForm.computeIfAbsent(form, f -> new ArrayList<>());
            // With each of them and not with the first alone: else the order of the answers would decide.
            if (twins.stream()
                    .anyMatch(twin -> !before.containsAll(List.of(twin, answer)) && !bank.hasBoth(twin, answer))) {
                return true;
            }
            twins.add(answer);
        }
        return false;
    }

    private boolean fits(Map<String, Object> body, Map<String, Object> part, Map<String, Object> schema) {
        try {
            // The other parts are left out: one of them may still wait for its answer.
            validator.check(schema, BodySection.BODY, withParts(body, List.of(part)));
            return true;
        } catch (InvalidBodyException e) {
            return false;
        }
    }

    private static void refuse(List<Violation> faults) {
        if (!faults.isEmpty()) {
            throw new InvalidInputException(faults);
        }
    }

    private static String fieldOf(int part, String name) {
        return PARTS + "[" + part + "]." + name;
    }

    private static Map<String, Object> withParts(Map<String, Object> body, List<Object> parts) {
        Map<String, Object> changed = new LinkedHashMap<>(body);
        changed.put(PARTS, parts);
        return changed;
    }

    private static List<Object> partsOf(Map<String, Object> body) {
        return body.get(PARTS) instanceof List<?> parts ? new ArrayList<>(parts) : new ArrayList<>();
    }

    private static int placeOf(List<Object> parts, String id) {
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i) instanceof Map<?, ?> part && id.equals(part.get(ID))) {
                return i;
            }
        }
        return -1;
    }

    private static Map<String, Object> copyOf(Map<?, ?> part) {
        Map<String, Object> copy = new LinkedHashMap<>();
        part.forEach((name, value) -> copy.put(String.valueOf(name), value));
        return copy;
    }

    private static List<String> keyOf(Map<?, ?> part) {
        return part.get(KEY) instanceof List<?> key
                ? key.stream().map(String::valueOf).toList()
                : List.of();
    }

    private static boolean isAnswered(Object part) {
        return part instanceof Map<?, ?> known && !keyOf(known).isEmpty();
    }

    private static String answerOf(Map<String, Object> part) {
        List<String> key = keyOf(part);
        return key.isEmpty() ? null : String.join("/", key);
    }

    /** Gives the words of the bank as the document writes them, or none when there is no bank. */
    static Stream<String> wordsOf(Map<String, Object> sharedBody) {
        return sharedBody != null && sharedBody.get("bank") instanceof List<?> words
                ? words.stream()
                        .filter(Map.class::isInstance)
                        .map(word -> ((Map<?, ?>) word).get("text"))
                        .filter(String.class::isInstance)
                        .map(String.class::cast)
                : Stream.empty();
    }

    /** Gives the right answers of every part of a task. */
    static List<List<String>> keysOf(Map<String, Object> body) {
        return partsOf(body).stream()
                .filter(Map.class::isInstance)
                .map(part -> keyOf((Map<?, ?>) part))
                .toList();
    }

    /** The words of a bank as the document writes them, and the first word of each compared form. */
    private record Bank(Set<String> texts, Map<String, String> byForm) {

        static Bank of(Map<String, Object> sharedBody) {
            Set<String> texts = new HashSet<>();
            Map<String, String> byForm = new HashMap<>();
            wordsOf(sharedBody).forEach(text -> {
                texts.add(text);
                byForm.putIfAbsent(PhraseMatcher.normalized(text), text);
            });
            // A sign without a letter, as the dash of "no article", has no form: it is found by its own text only.
            byForm.remove("");
            return new Bank(texts, byForm);
        }

        // The very text goes first: a bank may hold polish and Polish. The form of a long text is not looked for, as
        // millions of characters would take seconds under the lock.
        String spellingOf(String answer, boolean isTooLong) {
            return Stream.of(answer, answer.strip())
                    .filter(texts::contains)
                    .findFirst()
                    .orElseGet(() -> isTooLong ? null : byForm.get(PhraseMatcher.normalized(answer)));
        }

        boolean hasBoth(String one, String other) {
            return texts.contains(one) && texts.contains(other);
        }
    }
}
