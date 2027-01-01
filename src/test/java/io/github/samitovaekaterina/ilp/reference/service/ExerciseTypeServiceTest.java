package io.github.samitovaekaterina.ilp.reference.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import io.github.samitovaekaterina.ilp.reference.model.ExerciseType;
import io.github.samitovaekaterina.ilp.reference.repository.ExerciseTypeRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ExerciseTypeServiceTest {

    private final ExerciseTypeService service = new ExerciseTypeService(new OneType());

    @Test
    void aTypeIsGivenWithItsCodeAndTheSchemaOfItsBodies() {
        assertThat(service.typeOf(7L)).isEqualTo(new ExerciseTypeInfo("gap_bank", Map.of("type", "object")));
    }

    @Test
    void aNumberWithoutATypeIsAFaultOfTheCatalogue() {
        assertThatIllegalStateException()
                .isThrownBy(() -> service.typeOf(8L))
                .withMessage("The catalogue has no type of exercises 8");
    }

    private static final class OneType implements ExerciseTypeRepository {

        @Override
        public Optional<ExerciseType> findById(Long id) {
            ExerciseType type = new ExerciseType() {};
            ReflectionTestUtils.setField(type, "code", "gap_bank");
            ReflectionTestUtils.setField(type, "bodySchema", Map.of("type", "object"));
            return id == 7 ? Optional.of(type) : Optional.empty();
        }

        @Override
        public List<ExerciseType> findAll() {
            throw new AssertionError("One type is asked for, not all of them");
        }
    }
}
