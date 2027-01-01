package io.github.samitovaekaterina.ilp.reference.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import io.github.samitovaekaterina.ilp.reference.model.FlagReason;
import io.github.samitovaekaterina.ilp.reference.repository.FlagReasonRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class FlagReasonServiceTest {

    private final FlagReasonService service = new FlagReasonService(new OneReason());

    @Test
    void aReasonIsFoundByItsNumberAndByItsCode() {
        assertThat(service.codeOf(7L)).isEqualTo("multiple_answers");
        assertThat(service.idOf("multiple_answers")).isEqualTo(7L);
    }

    @Test
    void aMissingReasonIsAFaultOfTheCatalogue() {
        assertThatIllegalStateException()
                .isThrownBy(() -> service.codeOf(8L))
                .withMessage("The catalogue has no reason of flags 8");
        assertThatIllegalStateException()
                .isThrownBy(() -> service.idOf("unheard_of"))
                .withMessage("The catalogue has no reason of flags unheard_of");
    }

    private static final class OneReason implements FlagReasonRepository {

        private final FlagReason reason = new FlagReason() {};

        private OneReason() {
            ReflectionTestUtils.setField(reason, "id", 7L);
            ReflectionTestUtils.setField(reason, "code", "multiple_answers");
        }

        @Override
        public Optional<FlagReason> findById(Long id) {
            return Optional.of(reason).filter(known -> known.getId().equals(id));
        }

        @Override
        public Optional<FlagReason> findByCode(String code) {
            return Optional.of(reason).filter(known -> known.getCode().equals(code));
        }

        @Override
        public List<FlagReason> findAll() {
            throw new AssertionError("One reason is asked for, not all of them");
        }
    }
}
