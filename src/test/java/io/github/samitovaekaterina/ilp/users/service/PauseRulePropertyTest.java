package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

class PauseRulePropertyTest {

    @Property
    void oneMoreFailureNeverShortensThePauseAndThePauseNeverPassesTheLimit(
            @ForAll @IntRange(min = 0, max = 1_000_000) int failures) {
        assertThat(PauseRule.after(failures + 1)).isGreaterThanOrEqualTo(PauseRule.after(failures));
        assertThat(PauseRule.after(failures)).isLessThanOrEqualTo(PauseRule.LONGEST_PAUSE);
    }

    @Property
    void fewerThanThreeFailuresBringNoPauseAndNeitherDoesANumberThatCannotBeACount(
            @ForAll @IntRange(min = Integer.MIN_VALUE, max = 2) int failures) {
        assertThat(PauseRule.after(failures)).isZero();
    }
}
