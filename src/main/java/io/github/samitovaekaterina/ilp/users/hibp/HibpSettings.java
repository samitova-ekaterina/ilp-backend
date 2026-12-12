package io.github.samitovaekaterina.ilp.users.hibp;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** How to reach Have I Been Pwned: the address and the time limits. */
@ConfigurationProperties("ilp.security.leaked-passwords")
public record HibpSettings(String baseUrl, Duration connectTimeout, Duration readTimeout) {}
