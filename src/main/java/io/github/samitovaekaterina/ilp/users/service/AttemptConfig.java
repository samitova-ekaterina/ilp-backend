package io.github.samitovaekaterina.ilp.users.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// Scheduling is switched on here by name: the clean-up must not depend on another library switching it on.
@Configuration
@EnableScheduling
@EnableConfigurationProperties(AttemptSettings.class)
public class AttemptConfig {}
