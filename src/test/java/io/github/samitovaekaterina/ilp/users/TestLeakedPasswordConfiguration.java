package io.github.samitovaekaterina.ilp.users;

import io.github.samitovaekaterina.ilp.users.service.LeakedPasswordService;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class TestLeakedPasswordConfiguration {

    // Takes the place of the real service: no test sends a request to Have I Been Pwned.
    @Bean
    @Primary
    LeakedPasswordService noPasswordIsKnownToTheService() {
        return password -> false;
    }
}
