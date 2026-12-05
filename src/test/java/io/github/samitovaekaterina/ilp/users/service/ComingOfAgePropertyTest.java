package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

class ComingOfAgePropertyTest {

    @Property
    void theStoredDayIsAlwaysTheFirstOfAMonthAndNeverEarlierThanThe18thBirthday(
            @ForAll @IntRange(min = 1900, max = 2100) int year,
            @ForAll @IntRange(min = 1, max = 12) int month,
            @ForAll @IntRange(min = 1, max = 28) int dayOfBirth) {
        LocalDate adultFrom = new ComingOfAge(YearMonth.of(year, month)).adultFrom();

        LocalDate eighteenthBirthday = LocalDate.of(year + 18, month, dayOfBirth);
        assertThat(adultFrom.getDayOfMonth()).isEqualTo(1);
        // Later than the birthday, but by no more than a month: the person waits for the right as little as possible.
        assertThat(adultFrom).isAfter(eighteenthBirthday).isBeforeOrEqualTo(eighteenthBirthday.plusMonths(1));
    }
}
