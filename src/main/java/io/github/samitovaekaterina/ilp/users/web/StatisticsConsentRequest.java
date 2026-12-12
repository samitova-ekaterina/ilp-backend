package io.github.samitovaekaterina.ilp.users.web;

import jakarta.validation.constraints.NotNull;

/** The answer about the consent to statistics. */
public record StatisticsConsentRequest(
        // The answer has to be said: a form without it neither gives nor withdraws the consent.
        @NotNull Boolean given) {}
