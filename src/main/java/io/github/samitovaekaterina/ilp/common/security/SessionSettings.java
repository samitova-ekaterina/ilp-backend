package io.github.samitovaekaterina.ilp.common.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** How long a session lives, counted from the sign-in and not from the last request. */
@ConfigurationProperties("ilp.security")
public record SessionSettings(Duration sessionLifetime) {}
