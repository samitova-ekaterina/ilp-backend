package io.github.samitovaekaterina.ilp.reference;

import io.github.samitovaekaterina.ilp.reference.model.CefrLevel;
import io.github.samitovaekaterina.ilp.reference.repository.CefrLevelRepository;
import java.util.List;
import org.springframework.test.util.ReflectionTestUtils;

public final class TestCefrLevels {

    private TestCefrLevels() {}

    // The class of the table has no setters on purpose, so a fast test fills its fields directly.
    public static CefrLevel level(long id, String name, int sortOrder) {
        CefrLevel level = new CefrLevel() {};
        ReflectionTestUtils.setField(level, "id", id);
        ReflectionTestUtils.setField(level, "name", name);
        ReflectionTestUtils.setField(level, "sortOrder", sortOrder);
        return level;
    }

    /** A repository that holds the given levels in memory, in the given order. */
    public static CefrLevelRepository repositoryOf(CefrLevel... levels) {
        return () -> List.of(levels);
    }
}
