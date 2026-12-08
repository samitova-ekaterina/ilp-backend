package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

// Fails on purpose: this branch only shows that a red pipeline blocks the merge.
class PipelineTrialTest {

    @Test
    void failsOnPurposeToShowThatARedBranchCannotBeMerged() {
        assertThat(1).isEqualTo(2);
    }
}
