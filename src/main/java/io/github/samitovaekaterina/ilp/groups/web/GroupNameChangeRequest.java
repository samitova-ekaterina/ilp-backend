package io.github.samitovaekaterina.ilp.groups.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** The new name of a group. */
public record GroupNameChangeRequest(
        @Schema(description = "Not empty and not longer than 100 characters.")
        String name) {}
