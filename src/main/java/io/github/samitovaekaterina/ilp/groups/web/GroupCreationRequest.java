package io.github.samitovaekaterina.ilp.groups.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** The form of a new group as the screen sends it. */
// No checks of the form here: the service checks every rule and names every fault in one answer.
public record GroupCreationRequest(
        @Schema(description = "Not empty and not longer than 100 characters.")
        String name,

        @Schema(description = "The code of a language from the list of languages.")
        String studyLanguage,

        @Schema(
                description = "The name of the teacher that learners see: needed while the account has no name; not "
                        + "empty and not longer than 100 characters.")
        String displayName) {}
