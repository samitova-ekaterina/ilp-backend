package io.github.samitovaekaterina.ilp.reference.service;

import static io.github.samitovaekaterina.ilp.reference.TestCefrLevels.level;
import static io.github.samitovaekaterina.ilp.reference.TestCefrLevels.repositoryOf;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CefrLevelServiceTest {

    @Test
    void levelsAreReturnedWithTheirRowNumbersInTheOrderOfTheRepository() {
        CefrLevelService service = new CefrLevelService(repositoryOf(level(7, "A2", 2), level(3, "B1", 3)));

        assertThat(service.findAll()).containsExactly(new CefrLevelInfo(7L, "A2"), new CefrLevelInfo(3L, "B1"));
    }
}
