package io.github.samitovaekaterina.ilp.users.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** The form of the settings: the name, the language of the screen and the time zone. */
// Every field may be left out: what is not sent stays as it is. The rules are checked by the service.
public record ProfileChangeRequest(
        @Schema(description = "The name other users see: not empty and not longer than 100 characters.")
        String displayName,

        @Schema(description = "The code of a language from the list of languages.")
        String interfaceLanguage,

        @Schema(description = "The name of a time zone, such as Europe/Vilnius.")
        String timeZone) {}
