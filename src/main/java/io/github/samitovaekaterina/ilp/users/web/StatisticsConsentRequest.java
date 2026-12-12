package io.github.samitovaekaterina.ilp.users.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** The answer about the consent to statistics. */
public record StatisticsConsentRequest(
        // The answer has to be said: a form without it neither gives nor withdraws the consent.
        @Schema(description = "true gives the consent, false withdraws it.") @NotNull
        Boolean given) {}
