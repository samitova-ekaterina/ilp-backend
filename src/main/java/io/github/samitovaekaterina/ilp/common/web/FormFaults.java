package io.github.samitovaekaterina.ilp.common.web;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import java.util.List;
import org.springframework.util.Assert;
import org.springframework.validation.Errors;

/** What the check of a form has found, as a list a service adds the broken rules of its own to. */
public final class FormFaults {

    private FormFaults() {}

    /** Every fault with its field and with the same name of the reason as in a form refused at once. */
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
