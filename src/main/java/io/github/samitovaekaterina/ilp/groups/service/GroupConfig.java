package io.github.samitovaekaterina.ilp.groups.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Switches on the settings of the groups. */
@Configuration
@EnableConfigurationProperties(GroupSettings.class)
public class GroupConfig {}
