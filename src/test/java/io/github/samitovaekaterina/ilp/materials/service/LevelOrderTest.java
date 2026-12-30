package io.github.samitovaekaterina.ilp.materials.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class LevelOrderTest {

    @Test
    void withoutTheParameterTheLevelsGoUp() {
        assertThat(LevelOrder.of(null)).contains(LevelOrder.ASCENDING);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "level      | ASCENDING",
                "level,asc  | ASCENDING",
                "level,ASC  | ASCENDING",
                "level,Asc  | ASCENDING",
                "level,desc | DESCENDING",
                "level,DESC | DESCENDING",
                "level,dEsC | DESCENDING"
            })
    void theLevelAloneOrWithADirectionInAnyCaseIsAnOrder(String value, LevelOrder order) {
        assertThat(LevelOrder.of(List.of(value))).contains(order);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                " ",
                "name",
                "name,asc",
                "Level",
                "LEVEL,asc",
                "level,",
                "level,up",
                "level,down",
                "level,descending",
                "level,ascending",
                "level,asc,",
                "level,asc,name",
                "level, asc",
                "level,asc ",
                " level",
                "level ",
                "level;asc",
                "levels",
                "level\u200B",
                "level\u0000",
                "level,de\u017Fc",
                "level,a\u017Fc",
                "asc",
                ",asc"
            })
    void anyOtherValueIsNoOrder(String value) {
        assertThat(LevelOrder.of(List.of(value))).isEmpty();
    }

    @Test
    void severalValuesOrNoneAreNoOrder() {
        assertThat(LevelOrder.of(List.of())).isEmpty();
        assertThat(LevelOrder.of(List.of("level", "level"))).isEmpty();
        assertThat(LevelOrder.of(List.of("level,asc", "level,desc"))).isEmpty();
        assertThat(LevelOrder.of(Arrays.asList((String) null))).isEmpty();
    }
}
