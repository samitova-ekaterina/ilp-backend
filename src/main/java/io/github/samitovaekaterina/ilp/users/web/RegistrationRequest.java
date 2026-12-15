package io.github.samitovaekaterina.ilp.users.web;

import io.github.samitovaekaterina.ilp.users.service.RegistrationCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The form of registration as the screen sends it. */
public record RegistrationRequest(
        @NotBlank @Email @Size(max = 254) String email,

        @Schema(description = "From 15 to 128 characters, and a password from known leaks is refused.") @NotBlank
        String password,

        @Schema(description = "The code of a country from the list of countries.") @NotBlank
        String countryCode,

        @Schema(
                description = "14-17 or adult, and the value below-consent-age is refused with a reason of the same "
                        + "name.")
        @NotBlank
        String ageGroup,

        @Schema(description = "Needed only for the group 14-17 and not read for adults.")
        Integer birthYear,

        @Schema(description = "Needed only for the group 14-17 and not read for adults.")
        Integer birthMonth,

        @Schema(description = "learner or teacher, and a user from the group 14-17 does not register as a teacher.")
        @NotBlank
        String role,

        @Schema(description = "The number of the policy version in force, and an outdated number is refused.") @NotBlank
        String acceptedPolicyVersion,

        @NotNull Boolean statisticsConsent,

        @Schema(description = "The code of a language from the list of languages.") @NotBlank
        String interfaceLanguage,

        @Schema(
                description = "The name of a time zone, such as Europe/Vilnius, and an offset such as +02:00 is not "
                        + "accepted.")
        @NotBlank
        String timeZone) {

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
