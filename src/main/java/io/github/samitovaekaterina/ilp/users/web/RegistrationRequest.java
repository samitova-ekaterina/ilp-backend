package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.users.service.RegistrationCommand;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The form of registration as the screen sends it. */
public record RegistrationRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank String password,
        @NotBlank String countryCode,
        @NotBlank String ageGroup,
        Integer birthYear,
        Integer birthMonth,
        @NotBlank String role,
        @NotBlank String acceptedPolicyVersion,
        @NotNull Boolean statisticsConsent,
        @NotBlank String interfaceLanguage,
        @NotBlank String timeZone) {

    RegistrationCommand toCommand() {
        return new RegistrationCommand(
                email,
                password,
                countryCode,
                ageGroup,
                birthYear,
                birthMonth,
                role,
                acceptedPolicyVersion,
                // A missing answer is a fault of the form; here it only must not break the handing over.
                Boolean.TRUE.equals(statisticsConsent),
                interfaceLanguage,
                timeZone);
    }

    // Without the values: this text may reach the log, and it would carry the password and the e-mail.
    @Override
    public String toString() {
        return "RegistrationRequest[...]";
    }
}
