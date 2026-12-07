package io.github.samitovaekaterina.ilp.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.validation.FieldError;
import org.springframework.validation.MapBindingResult;
import org.springframework.validation.ObjectError;

class FormFaultsTest {

    private final MapBindingResult checkOfTheForm = new MapBindingResult(new HashMap<>(), "form");

    @Test
    void everyFaultIsNamedWithItsFieldAndWithTheReasonInKebabCaseInTheOrderItWasFound() {
        checkOfTheForm.addError(fault("email", "Email", "not an address"));
        checkOfTheForm.addError(fault("password", "NotBlank", " "));

        List<Violation> faults = FormFaults.of(checkOfTheForm);

        assertThat(faults).containsExactly(new Violation("email", "email"), new Violation("password", "not-blank"));
    }

    @Test
    void aFieldThatIsNotFilledInIsNamedOnlyAsSuch() {
        checkOfTheForm.addError(fault("email", "Email", "   "));
        checkOfTheForm.addError(fault("email", "NotBlank", "   "));

        assertThat(FormFaults.of(checkOfTheForm)).containsExactly(new Violation("email", "not-blank"));
    }

    @Test
    void theValueTypedByThePersonIsNotCarriedOn() {
        checkOfTheForm.addError(fault("password", "Size", "a typed secret"));

        assertThat(FormFaults.of(checkOfTheForm).toString()).doesNotContain("a typed secret");
    }

    @Test
    void aFormInWhichNothingWasFoundGivesAnEmptyList() {
        assertThat(FormFaults.of(checkOfTheForm)).isEmpty();
    }

    @Test
    void aFaultOfTheWholeFormIsNotDroppedSilently() {
        checkOfTheForm.addError(new ObjectError("form", new String[] {"Consistent"}, null, null));

        assertThatThrownBy(() -> FormFaults.of(checkOfTheForm)).isInstanceOf(IllegalStateException.class);
    }

    private static FieldError fault(String field, String rule, String typed) {
        return new FieldError("form", field, typed, false, new String[] {rule + ".form." + field, rule}, null, null);
    }
}
