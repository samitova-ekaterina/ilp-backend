package io.github.samitovaekaterina.ilp.practice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import io.github.samitovaekaterina.ilp.practice.model.CloseReason;
import io.github.samitovaekaterina.ilp.practice.model.TaskIssue;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TaskIssueTest {

    private static final Instant ISSUED = Instant.parse("2026-12-02T08:00:00Z");

    private final TaskIssue issue = new TaskIssue("K7WQM2XR23", 1L, 2L, 3L, ISSUED);

    @Test
    void aClosedIssueKeepsItsFirstReasonAndMoment() {
        issue.close(CloseReason.ANSWERED, ISSUED.plusSeconds(5));

        Instant later = ISSUED.plusSeconds(9);
        assertThatIllegalStateException().isThrownBy(() -> issue.close(CloseReason.WITHDRAWN, later));
        assertThat(issue.getCloseReason()).isEqualTo(CloseReason.ANSWERED);
        assertThat(issue.getClosedAt()).isEqualTo(ISSUED.plusSeconds(5));
    }

    // The clock of a server may be set back between the two moments, and the database refuses a closing before the
    // issue.
    @Test
    void anIssueIsNotClosedBeforeItWasGivenWhenTheClockWasSetBack() {
        issue.close(CloseReason.WITHDRAWN, ISSUED.minusSeconds(2));

        assertThat(issue.getClosedAt()).isEqualTo(ISSUED);
    }
}
