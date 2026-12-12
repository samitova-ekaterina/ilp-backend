package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.users.service.Profile;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Set;

/** What a signed-in person sees about the own account. */
// Neither the number of the row nor the hash of the password: the screen needs neither.
public record MeResponse(
        String email,

        @Schema(
                types = {"string", "null"},
                description = "Null until the person has entered a name.")
        String displayName,

        List<String> roles,
        String interfaceLanguage,
        String timeZone,
        boolean emailConfirmed,
        boolean statisticsConsentQuestionPending,

        @Schema(description = "Whether the consent to statistics is in force now.")
        boolean statisticsConsent) {

    static MeResponse from(Profile profile, Set<Role> roles) {
        return new MeResponse(
                profile.email(),
                profile.displayName(),
                roles.stream().sorted().map(Role::word).toList(),
                profile.interfaceLanguage(),
                profile.timeZone(),
                profile.emailConfirmed(),
                profile.statisticsConsentQuestionPending(),
                profile.statisticsConsent());
    }
}
