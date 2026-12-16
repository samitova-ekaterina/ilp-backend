package io.github.samitovaekaterina.ilp.users.service;

import java.time.LocalDate;
import java.time.YearMonth;

/** The month of birth of a learner under 18: enough to tell when the learner becomes an adult. */
public record ComingOfAge(YearMonth birthMonth) {

    private static final int ADULT_AGE = 18;

    /** Gives the day the learner becomes an adult. It is the first day of the month after the 18th birthday. */
    public LocalDate adultFrom() {
        return birthMonth.plusYears(ADULT_AGE).plusMonths(1).atDay(1);
    }

    public boolean isAdultOn(LocalDate day) {
        return !adultFrom().isAfter(day);
    }

    /**
     * Tells whether a user born in this month is younger than the given age on the given day. Only the month of the day
     * counts. In the month of the birthday, the user already counts as having that age.
     */
    public boolean isYoungerThan(int age, LocalDate day) {
        return birthMonth.plusYears(age).isAfter(YearMonth.from(day));
    }
}
