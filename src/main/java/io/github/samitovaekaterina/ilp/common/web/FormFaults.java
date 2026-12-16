package io.github.samitovaekaterina.ilp.common.web;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import java.util.List;
import org.springframework.util.Assert;
import org.springframework.validation.Errors;

/** What the check of a form found, as a list a service adds its own broken rules to. */
public final class FormFaults {

    private FormFaults() {}

    /**
     * Gives the faults of fields the check of a form has found. An empty field keeps only the reason that it is not
     * filled in. The check must have found no fault of the whole form, only faults of fields.
     */
    public static List<Violation> of(Errors checkOfTheForm) {
        // Dropped silently, such a fault would let the form through.
        Assert.state(!checkOfTheForm.hasGlobalErrors(), "A fault of the whole form has no field to be named with");
        List<FieldViolation> found = checkOfTheForm.getFieldErrors().stream()
                .map(error -> FieldViolation.of(error.getField(), error))
                .toList();
        return FieldViolation.withOneReasonForAnEmptyField(found).stream()
                .map(fault -> new Violation(fault.field(), fault.code()))
                .toList();
    }
}
