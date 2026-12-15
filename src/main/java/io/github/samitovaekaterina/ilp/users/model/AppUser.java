package io.github.samitovaekaterina.ilp.users.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/** An account: the person, the sign-in data and the settings. */
// Only the columns the code works with; the others keep the default values the database gives them.
@Entity
@Table(schema = "core", name = "app_user")
public class AppUser extends BaseEntity {

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    // A row of another module is referred to by its number, not by its table class.
    @Column(name = "country_id", nullable = false)
    private Long countryId;

    @Enumerated(EnumType.STRING)
    @Column(name = "age_group", nullable = false)
    private AgeGroup ageGroup;

    @Enumerated(EnumType.STRING)
    @Column(name = "registration_role", nullable = false)
    private RegistrationRole registrationRole;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "interface_language_id", nullable = false)
    private Long interfaceLanguageId;

    @Column(name = "registered_at", nullable = false)
    private Instant registeredAt;

    @Column(name = "time_zone", nullable = false)
    private String timeZone;

    @Column(nullable = false)
    private boolean teaches;

    @Column(nullable = false)
    private boolean learns;

    @Column(name = "adult_from")
    private LocalDate adultFrom;

    @Column(name = "email_confirmed_at")
    private Instant emailConfirmedAt;

    @Column(name = "statistics_consent_question_pending", nullable = false)
    private boolean statisticsConsentQuestionPending;

    protected AppUser() {}

    public AppUser(
            String email,
            String passwordHash,
            Long countryId,
            AgeGroup ageGroup,
            RegistrationRole registrationRole,
            Long interfaceLanguageId,
            Instant registeredAt,
            String timeZone,
            LocalDate adultFrom) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.countryId = countryId;
        this.ageGroup = ageGroup;
        this.registrationRole = registrationRole;
        this.interfaceLanguageId = interfaceLanguageId;
        this.registeredAt = registeredAt;
        this.timeZone = timeZone;
        // Who registers as a teacher teaches from the first day.
        this.teaches = registrationRole == RegistrationRole.TEACHER;
        // Who registers as a learner learns from the first day.
        this.learns = registrationRole == RegistrationRole.LEARNER;
        this.adultFrom = adultFrom;
    }

    public String getEmail() {
        return email;
    }

    /** Replaces the e-mail address of the account. Only while the address is not confirmed. */
    public void correctEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void changePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public AgeGroup getAgeGroup() {
        return ageGroup;
    }

    public RegistrationRole getRegistrationRole() {
        return registrationRole;
    }

    public Long getInterfaceLanguageId() {
        return interfaceLanguageId;
    }

    public boolean isTeaches() {
        return teaches;
    }

    public boolean isLearns() {
        return learns;
    }

    public LocalDate getAdultFrom() {
        return adultFrom;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getTimeZone() {
        return timeZone;
    }

    public void changeDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public void changeInterfaceLanguage(Long interfaceLanguageId) {
        this.interfaceLanguageId = interfaceLanguageId;
    }

    public void changeTimeZone(String timeZone) {
        this.timeZone = timeZone;
    }

    /** Marks the account as teaching. Only for an adult. The database refuses it for a user from the 14-17 group. */
    public void startTeaching() {
        teaches = true;
    }

    public void startLearning() {
        learns = true;
    }

    public boolean isEmailConfirmed() {
        return emailConfirmedAt != null;
    }

    public void confirmEmail(Instant moment) {
        emailConfirmedAt = moment;
    }

    public boolean isStatisticsConsentQuestionPending() {
        return statisticsConsentQuestionPending;
    }

    public void answerTheStatisticsQuestion() {
        statisticsConsentQuestionPending = false;
    }

    /**
     * Moves the account to the adult group. Also erases the day of coming of age and asks about the statistics consent
     * anew.
     */
    public void becomeAdult() {
        ageGroup = AgeGroup.ADULT;
        adultFrom = null;
        statisticsConsentQuestionPending = true;
    }
}
