package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.users.service.Profile;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Set;

/** What a signed-in user sees about the own account. */
// Neither the number of the row nor the hash of the password: the screen needs neither.
public record MeResponse(
        String email,

        @Schema(
                types = {"string", "null"},
                description = "Null until the user has entered a name.")
        String displayName,

        @Schema(description = "The words learner and teacher.")
        List<String> roles,

        @Schema(description = "14-17 or adult, and a user who has come of age becomes adult at the next sign-in.")
        String ageGroup,

        @Schema(description = "The code of a language from the list of languages.")
        String interfaceLanguage,

        @Schema(description = "The name of a time zone, such as Europe/Vilnius.")
        String timeZone,

        boolean emailConfirmed,

        @Schema(description = "True when the user has come of age and is asked about the consent to statistics anew.")
        boolean statisticsConsentQuestionPending,

        @Schema(description = "Whether the consent to statistics is in force now.")
        boolean statisticsConsent) {

    static MeResponse from(Profile profile, Set<Role> roles) {
        return new MeResponse(
                profile.email(),
                profile.displayName(),
                roles.stream().sorted().map(Role::word).toList(),
                profile.ageGroup().getWord(),
                profile.interfaceLanguage(),
                profile.timeZone(),
                profile.emailConfirmed(),
                profile.statisticsConsentQuestionPending(),
                profile.statisticsConsent());
    }
}
