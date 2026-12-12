package io.github.samitovaekaterina.ilp.common.code;

import java.security.SecureRandom;
import java.util.random.RandomGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The source of randomness of the codes: one for the application, and a test gives its own. */
@Configuration
public class RandomCodesConfig {

    @Bean
    RandomGenerator randomForCodes() {
        // Not getInstanceStrong(): it may wait until the system has gathered enough randomness.
        return new SecureRandom();
    }
}
