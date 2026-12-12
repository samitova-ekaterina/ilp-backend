package io.github.samitovaekaterina.ilp.users.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** How long a count of failed attempts is kept after its last failure. */
@ConfigurationProperties("ilp.security.failed-attempts")
public record AttemptSettings(Duration forgetAfter) {}
