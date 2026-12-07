package io.github.samitovaekaterina.ilp.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.support.DefaultMessageSourceResolvable;

class FieldViolationTest {

    @Test
    void reasonIsTheNameOfTheBrokenRuleInKebabCase() {
        MessageSourceResolvable error =
                new DefaultMessageSourceResolvable(new String[] {"NotBlank.form.name", "NotBlank"});

        FieldViolation violation = FieldViolation.of("name", error);

        assertThat(violation).isEqualTo(new FieldViolation("name", "not-blank"));
    }

    @Test
    void errorWithoutCodesGetsTheGeneralReason() {
        MessageSourceResolvable error = new DefaultMessageSourceResolvable(new String[0]);

        FieldViolation violation = FieldViolation.of("name", error);

        assertThat(violation.code()).isEqualTo("invalid");
    }

    @Test
    void aFieldThatIsNotFilledInKeepsOnlyThisReasonAndTheOtherFieldsKeepTheirPlaces() {
        List<FieldViolation> found = List.of(
                new FieldViolation("email", "email"),
                new FieldViolation("password", "size"),
                new FieldViolation("email", "not-blank"));

        assertThat(FieldViolation.withOneReasonForAnEmptyField(found))
                .containsExactly(new FieldViolation("password", "size"), new FieldViolation("email", "not-blank"));
    }

    @Test
    void aFilledInFieldKeepsAllItsReasons() {
        List<FieldViolation> found = List.of(new FieldViolation("email", "email"), new FieldViolation("email", "size"));

        assertThat(FieldViolation.withOneReasonForAnEmptyField(found)).isEqualTo(found);
    }

    @Test
    void everyNameOfNotFilledInCountsAndOnlyTheFirstOfThemIsKeptForAField() {
        List<FieldViolation> found = List.of(
                new FieldViolation("consent", "not-null"),
                new FieldViolation("consent", "not-blank"),
                new FieldViolation("tags", "size"),
                new FieldViolation("tags", "not-empty"),
                new FieldViolation("name", "not-blank"));

        assertThat(FieldViolation.withOneReasonForAnEmptyField(found))
                .containsExactly(
                        new FieldViolation("consent", "not-null"),
                        new FieldViolation("tags", "not-empty"),
                        new FieldViolation("name", "not-blank"));
    }
}
