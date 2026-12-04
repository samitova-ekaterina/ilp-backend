package io.github.samitovaekaterina.ilp.users.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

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

    @Column(name = "interface_language_id", nullable = false)
    private Long interfaceLanguageId;

    @Column(name = "registered_at", nullable = false)
    private Instant registeredAt;

    @Column(name = "time_zone", nullable = false)
    private String timeZone;

    @Column(nullable = false)
    private boolean teaches;

    @Column(name = "adult_from")
    private LocalDate adultFrom;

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
        this.adultFrom = adultFrom;
    }

    public String getEmail() {
        return email;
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

    public LocalDate getAdultFrom() {
        return adultFrom;
    }
}
