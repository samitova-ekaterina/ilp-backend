package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import java.util.Set;

/** What a signed-in user may know about the own account, the roles included, as one read of it. */
public record Profile(
        String email,
        String displayName,
        Set<Role> roles,
        AgeGroup ageGroup,
        String interfaceLanguage,
        String timeZone,
        boolean emailConfirmed,
        boolean statisticsConsentQuestionPending,
        boolean statisticsConsent) {}
