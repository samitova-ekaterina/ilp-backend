package io.github.samitovaekaterina.ilp.users.service;

/** What a person asks for when registering, as the form sent it. */
public record RegistrationCommand(
        String email,
        String password,
        String countryCode,
        String ageGroup,
        Integer birthYear,
        Integer birthMonth,
        String role,
        String acceptedPolicyVersion,
        boolean statisticsConsent,
        String interfaceLanguage,
        String timeZone) {

    /** The choice of a person younger than the age of consent of the country: no account is created for it. */
    public static final String BELOW_CONSENT_AGE = "below-consent-age";

    // Without the values: this text may reach the log, and it would carry the password and the e-mail.
    @Override
    public String toString() {
        return "RegistrationCommand[...]";
    }
}
