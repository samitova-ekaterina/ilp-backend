package io.github.samitovaekaterina.ilp.users.web;

import jakarta.validation.constraints.NotNull;

// The answer has to be said: a form without it neither gives nor withdraws the consent.
public record StatisticsConsentRequest(@NotNull Boolean given) {}
