package io.github.samitovaekaterina.ilp.materials.parsing.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ExerciseLayoutTest extends DocumentOfLines {

    @BeforeEach
    void theDocumentStartsWithAnExercise() {
        bold("Exercise 1-The Story");
    }

    // The layout

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "1. Who? / a. Anna / b. Maria; QUESTION_WITH_OPTIONS",
                "1. Who ___ it? / a. is / b. was; QUESTION_WITH_OPTIONS",
                "1. Who? / a. Anna / b. Maria / 2. Who? / a. Anna / b. Maria / 3. Why?; QUESTION_WITH_OPTIONS",
                "1. Who? / a. Anna / b. Maria / 2. Why?; UNKNOWN",
                "a. Anna / b. Maria / 1. a cook / 2. a teacher; TWO_COLUMNS",
                "a. Anna / b. Maria / 1. ____ a cook; TWO_COLUMNS",
                "a. Anna / b. Maria / 1. Who? / a. Dan / b. Eve; QUESTION_WITH_OPTIONS",
                "a. Anna / b. Maria / 1. Who? / a. Dan / b. Eve / 2. Why?; SENTENCES",
                "1. Anna ___ a cook.; TEXT_WITH_GAPS",
                "1. Anna --- a cook.; TEXT_WITH_GAPS",
                "1. Anna .... a cook.; TEXT_WITH_GAPS",
                "1. Anna \u2026\u2026 a cook.; TEXT_WITH_GAPS",
                "1. Anna (  ) a cook.; SENTENCES",
                "1. Well... Anna \u2026 (Maria) a cook.; SENTENCES",
                "1. Anna ___ a cook. / 2. Maria ___ a cook. / 3. Dan is a cook.; TEXT_WITH_GAPS",
                "1. Anna ___ a cook. / 2. Dan is a cook.; UNKNOWN",
                "1. Anna is a well--known cook. / 2. Dan __ is.; SENTENCES",
                "Talk about Anna.; UNKNOWN"
            })
    void theLayoutIsToldByWhatStandsInTheExercise(String lines, ExerciseLayout layout) {
        for (String line : lines.split(" / ")) {
            text(line);
        }

        assertThat(only().layout()).isEqualTo(layout);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "1. Who? / 2. Why? / so; true",
                "1. Who? / and / 2. Why? / so; false",
                "1. Who? / and / 2. Why?; false",
                "1. Who? / 2. Why? / a. yes / b. no; true",
                "1. Who? / so; false",
                "no items; false"
            })
    void theTailIsLongWhenTheLastItemTakesMoreLinesThanAnyOther(String lines, boolean isLong) {
        for (String line : lines.split(" / ")) {
            text(line);
        }

        assertThat(only().body().hasALongTail()).isEqualTo(isLong);
    }

    private ExerciseBlock only() {
        return exercises().getFirst();
    }
}
