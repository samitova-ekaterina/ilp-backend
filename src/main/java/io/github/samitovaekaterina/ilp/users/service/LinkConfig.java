package io.github.samitovaekaterina.ilp.users.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Switches on the settings of the links from letters. */
@Configuration
@EnableConfigurationProperties(LinkSettings.class)
public class LinkConfig {}
