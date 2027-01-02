package io.github.samitovaekaterina.ilp.practice.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.practice.service.Attempt;
import io.github.samitovaekaterina.ilp.practice.service.BankWord;
import io.github.samitovaekaterina.ilp.practice.service.ShownPart;
import io.github.samitovaekaterina.ilp.practice.service.ShownTask;
import io.github.samitovaekaterina.ilp.practice.web.AttemptResponse.AttemptExercise;
import io.github.samitovaekaterina.ilp.practice.web.AttemptResponse.AttemptTask;
import io.github.samitovaekaterina.ilp.practice.web.AttemptResponse.Part;
import io.github.samitovaekaterina.ilp.practice.web.AttemptResponse.Word;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AttemptResponseTest {

    private static final Instant ISSUED = Instant.parse("2026-12-02T08:00:00Z");

    @Test
    void everyFieldOfTheAttemptIsAnsweredInItsPlace() {
        ShownTask task = new ShownTask(
                "EEEEEEEEEE",
                "gap_bank",
                "Complete.",
                List.of(new BankWord("w1", "scarf")),
                3,
                "My ___.",
                List.of(new ShownPart("g1", 3, "boots")));

        assertThat(AttemptResponse.from(new Attempt("K7WQM2XR23", ISSUED, task)))
                .isEqualTo(new AttemptResponse(
                        "K7WQM2XR23",
                        ISSUED,
                        new AttemptExercise("EEEEEEEEEE", "gap_bank", "Complete.", List.of(new Word("w1", "scarf"))),
                        new AttemptTask(3, "My ___.", List.of(new Part("g1", 3, "boots")))));
    }
}
