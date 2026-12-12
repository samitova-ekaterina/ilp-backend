package io.github.samitovaekaterina.ilp.common.web;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.MessageSourceResolvable;

/** A fault of one field in the answer: the field and the permanent name of the reason. */
public record FieldViolation(String field, String code) {

    // The names the standard checks give to a field that is not filled in.
    private static final Set<String> NOT_FILLED_IN = Set.of("not-blank", "not-null", "not-empty");

    // The value typed by the user is left out on purpose: it may be a password.
    static FieldViolation of(String field, MessageSourceResolvable error) {
        String[] codes = error.getCodes();
        String constraint = (codes != null && codes.length > 0) ? codes[codes.length - 1] : "invalid";
        return new FieldViolation(
                field, constraint.replaceAll("([a-z])([A-Z])", "$1-$2").toLowerCase(Locale.ROOT));
    }

    /** A field that is not filled in keeps only that reason: its other reasons merely follow from it. */
    static List<FieldViolation> withOneReasonForAnEmptyField(List<FieldViolation> found) {
        Set<String> emptyFields = found.stream()
                .filter(FieldViolation::saysNotFilledIn)
                .map(FieldViolation::field)
                .collect(Collectors.toSet());
        Set<String> alreadyNamed = new HashSet<>();
        List<FieldViolation> kept = new ArrayList<>();
        for (FieldViolation fault : found) {
            boolean ofAnEmptyField = emptyFields.contains(fault.field());
            if (!ofAnEmptyField || (fault.saysNotFilledIn() && alreadyNamed.add(fault.field()))) {
                kept.add(fault);
            }
        }
        return List.copyOf(kept);
    }

    private boolean saysNotFilledIn() {
        return NOT_FILLED_IN.contains(code);
    }
}
