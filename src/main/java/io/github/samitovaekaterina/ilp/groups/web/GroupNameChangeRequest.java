package io.github.samitovaekaterina.ilp.groups.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** The new name of a group. */
public record GroupNameChangeRequest(
        @Schema(description = "Not blank and at most 100 characters.")
        String name) {}
