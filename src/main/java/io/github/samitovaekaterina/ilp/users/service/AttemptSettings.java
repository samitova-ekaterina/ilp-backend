package io.github.samitovaekaterina.ilp.users.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ilp.security.failed-attempts")
public record AttemptSettings(Duration forgetAfter) {}
