package io.github.samitovaekaterina.ilp.users.service;

import java.time.LocalDate;
import java.time.YearMonth;

/** The month of birth of a learner under 18: enough to tell when the learner becomes an adult. */
public record ComingOfAge(YearMonth birthMonth) {

    private static final int ADULT_AGE = 18;

    /** The first day of the month after the 18th birthday. */
    public LocalDate adultFrom() {
        return birthMonth.plusYears(ADULT_AGE).plusMonths(1).atDay(1);
    }

    public boolean isAdultOn(LocalDate day) {
        return !adultFrom().isAfter(day);
    }

    /** Only the month of the day counts: in the month of the birthday the doubt is settled in favour of the person. */
    public boolean isYoungerThan(int age, LocalDate day) {
        return birthMonth.plusYears(age).isAfter(YearMonth.from(day));
    }
}
