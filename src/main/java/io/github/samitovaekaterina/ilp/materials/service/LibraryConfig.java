package io.github.samitovaekaterina.ilp.materials.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Switches on the settings of the library of materials. */
@Configuration
@EnableConfigurationProperties(LibrarySettings.class)
public class LibraryConfig {}
