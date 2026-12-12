package io.github.samitovaekaterina.ilp.groups.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** How long a new invitation to a group works. */
@ConfigurationProperties("ilp.groups")
public record GroupSettings(Duration invitationLifetime) {}
