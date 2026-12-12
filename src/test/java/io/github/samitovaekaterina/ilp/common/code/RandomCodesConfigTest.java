package io.github.samitovaekaterina.ilp.common.code;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import org.junit.jupiter.api.Test;

class RandomCodesConfigTest {

    @Test
    void theCodesOfTheApplicationComeFromACryptographicSourceOfRandomness() {
        assertThat(new RandomCodesConfig().randomForCodes()).isInstanceOf(SecureRandom.class);
    }
}
