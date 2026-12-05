package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class ComingOfAgeTest {

    private final ComingOfAge bornInMay2010 = new ComingOfAge(YearMonth.of(2010, 5));

    @Test
    void aPersonIsAnAdultFromTheFirstDayOfTheMonthAfterThe18thBirthday() {
        assertThat(bornInMay2010.adultFrom()).isEqualTo(LocalDate.of(2028, 6, 1));
    }

    @Test
    void aBirthdayInDecemberMovesTheDayIntoJanuaryOfTheNextYear() {
        assertThat(new ComingOfAge(YearMonth.of(2010, 12)).adultFrom()).isEqualTo(LocalDate.of(2029, 1, 1));
    }

    @Test
    void thePersonIsNotAnAdultUntilThatDayAndIsOneFromIt() {
        assertThat(bornInMay2010.isAdultOn(LocalDate.of(2028, 5, 31))).isFalse();
        assertThat(bornInMay2010.isAdultOn(LocalDate.of(2028, 6, 1))).isTrue();
        assertThat(bornInMay2010.isAdultOn(LocalDate.of(2030, 1, 15))).isTrue();
    }

    @Test
    void thePersonIsYoungerThan14UntilTheMonthOfThe14thBirthday() {
        assertThat(bornInMay2010.isYoungerThan(14, LocalDate.of(2024, 4, 30))).isTrue();
        assertThat(bornInMay2010.isYoungerThan(14, LocalDate.of(2024, 5, 1))).isFalse();
        assertThat(bornInMay2010.isYoungerThan(14, LocalDate.of(2025, 2, 10))).isFalse();
    }
}
