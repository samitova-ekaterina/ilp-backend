package io.github.samitovaekaterina.ilp.users.service;

/** What a signed-in person may know about the own account; the roles are kept in the session, not here. */
public record Profile(
        String email,
        String displayName,
        String interfaceLanguage,
        String timeZone,
        boolean emailConfirmed,
        boolean statisticsConsentQuestionPending,
        boolean statisticsConsent) {}
