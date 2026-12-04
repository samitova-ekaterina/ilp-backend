package io.github.samitovaekaterina.ilp.users.hibp;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ilp.security.leaked-passwords")
public record HibpSettings(String baseUrl, Duration connectTimeout, Duration readTimeout) {}
