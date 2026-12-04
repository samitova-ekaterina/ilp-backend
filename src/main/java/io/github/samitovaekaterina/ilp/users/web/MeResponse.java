package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.users.service.Profile;
import java.util.List;
import java.util.Set;

// Neither the number of the row nor the hash of the password: the screen needs neither.
public record MeResponse(
        String email,
        String displayName,
        List<String> roles,
        String interfaceLanguage,
        String timeZone,
        boolean emailConfirmed,
        boolean statisticsConsentQuestionPending) {

    static MeResponse from(Profile profile, Set<Role> roles) {
        return new MeResponse(
                profile.email(),
                profile.displayName(),
                roles.stream().sorted().map(Role::word).toList(),
                profile.interfaceLanguage(),
                profile.timeZone(),
                profile.emailConfirmed(),
                profile.statisticsConsentQuestionPending());
    }
}
