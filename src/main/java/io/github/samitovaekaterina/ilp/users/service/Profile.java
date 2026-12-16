package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.users.model.AgeGroup;

/** What a signed-in user may know about the own account; the roles are kept in the session, not here. */
public record Profile(
        String email,
        String displayName,
        AgeGroup ageGroup,
        String interfaceLanguage,
        String timeZone,
        boolean emailConfirmed,
        boolean statisticsConsentQuestionPending,
        boolean statisticsConsent) {}
