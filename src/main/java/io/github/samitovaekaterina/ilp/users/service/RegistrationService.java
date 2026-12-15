package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.reference.service.CountryInfo;
import io.github.samitovaekaterina.ilp.reference.service.CountryService;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.reference.service.PolicyInfo;
import io.github.samitovaekaterina.ilp.reference.service.PolicyVersionService;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import io.github.samitovaekaterina.ilp.users.model.ConsentKind;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** The rules of registration; the password is hashed here, before the short operation with the database begins. */
@Service
public class RegistrationService {

    static final String REGISTRATION = "registration";

    static final String UNKNOWN = "unknown";

    // The name the check of the form itself gives to a field that is not sent.
    static final String NOT_NULL = "not-null";

    static final String OUT_OF_RANGE = "out-of-range";

    static final String OUTDATED = "outdated";

    static final String TEACHER_UNDER_18 = "teacher-under-18";

    // Only to tell a year from a slip of the hand: nobody born before it registers as a person under 18.
    private static final int EARLIEST_YEAR_OF_BIRTH = 1900;

    private static final EventLog EVENTS = EventLog.of(RegistrationService.class);

    private final CountryService countryService;

    private final LanguageService languageService;

    private final PolicyVersionService policyVersionService;

    private final PasswordRules passwordRules;

    private final PasswordEncoder passwordEncoder;

    private final Accounts accounts;

    private final AttemptCounter attemptCounter;

    private final TakenEmailNotice takenEmailNotice;

    private final EmailConfirmation emailConfirmation;

    private final Clock clock;

    public RegistrationService(
            CountryService countryService,
            LanguageService languageService,
            PolicyVersionService policyVersionService,
            PasswordRules passwordRules,
            PasswordEncoder passwordEncoder,
            Accounts accounts,
            AttemptCounter attemptCounter,
            TakenEmailNotice takenEmailNotice,
            EmailConfirmation emailConfirmation,
            Clock clock) {
        this.countryService = countryService;
        this.languageService = languageService;
        this.policyVersionService = policyVersionService;
        this.passwordRules = passwordRules;
        this.passwordEncoder = passwordEncoder;
        this.accounts = accounts;
        this.attemptCounter = attemptCounter;
        this.takenEmailNotice = takenEmailNotice;
        this.emailConfirmation = emailConfirmation;
        this.clock = clock;
    }

    /**
     * Registers a new account and gives what its first session holds. Every broken rule comes in one list with the
     * faults of the form. Refuses a taken address, and its owner gets a letter. Refuses repeated attempts with a taken
     * address during a pause. The registration is written to the event log, and the confirmation letter is sent in the
     * background.
     */
    public SessionStart register(RegistrationCommand command, List<Violation> faultsOfTheForm) {
        List<Violation> violations = new ArrayList<>(faultsOfTheForm);
        // A field the check of the form has named gets no second reason: its value may be missing altogether.
        Set<String> named = faultsOfTheForm.stream().map(Violation::field).collect(Collectors.toSet());
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock);

        if (!named.contains("password")) {
            passwordRules
                    .faultOf(command.password())
                    .ifPresent(fault -> violations.add(new Violation("password", fault.getCode())));
        }
        Optional<CountryInfo> country = Optional.empty();
        if (!named.contains("countryCode")) {
            country = countryService.findByCode(command.countryCode());
            if (country.isEmpty()) {
                violations.add(new Violation("countryCode", UNKNOWN));
            }
        }
        Optional<Long> languageId = Optional.empty();
        if (!named.contains("interfaceLanguage")) {
            languageId = languageService.findIdByCode(command.interfaceLanguage());
            if (languageId.isEmpty()) {
                violations.add(new Violation("interfaceLanguage", UNKNOWN));
            }
        }
        // The list of names, not ZoneId.of: that one also accepts an offset such as "+02:00".
        if (!named.contains("timeZone") && !ZoneId.getAvailableZoneIds().contains(command.timeZone())) {
            violations.add(new Violation("timeZone", UNKNOWN));
        }
        PolicyInfo policy = policyVersionService.findCurrentInfo();
        if (!named.contains("acceptedPolicyVersion")
                && !policy.versionNumber().equals(command.acceptedPolicyVersion())) {
            violations.add(new Violation("acceptedPolicyVersion", OUTDATED));
        }
        Optional<RegistrationRole> role = Optional.empty();
        if (!named.contains("role")) {
            role = roleOf(command.role());
            if (role.isEmpty()) {
                violations.add(new Violation("role", UNKNOWN));
            }
        }
        Optional<AgeGroup> ageGroup = Optional.empty();
        LocalDate adultFrom = null;
        // Without the group there is nothing to compare the year and the month of birth with.
        if (!named.contains("ageGroup")) {
            ageGroup = ageGroupOf(command.ageGroup());
            if (RegistrationCommand.BELOW_CONSENT_AGE.equals(command.ageGroup())) {
                violations.add(new Violation("ageGroup", RegistrationCommand.BELOW_CONSENT_AGE));
            } else if (ageGroup.isEmpty()) {
                violations.add(new Violation("ageGroup", UNKNOWN));
            } else if (ageGroup.get() == AgeGroup.FROM_14_TO_17) {
                if (role.isPresent() && role.get() == RegistrationRole.TEACHER) {
                    violations.add(new Violation("role", TEACHER_UNDER_18));
                }
                Optional<String> faultOfTheYear = faultOfTheYearOfBirth(command.birthYear(), today);
                Optional<String> faultOfTheMonth = faultOfTheMonthOfBirth(command.birthMonth());
                faultOfTheYear.ifPresent(fault -> violations.add(new Violation("birthYear", fault)));
                faultOfTheMonth.ifPresent(fault -> violations.add(new Violation("birthMonth", fault)));
                if (faultOfTheYear.isEmpty() && faultOfTheMonth.isEmpty()) {
                    ComingOfAge comingOfAge = new ComingOfAge(YearMonth.of(command.birthYear(), command.birthMonth()));
                    boolean tooYoung = country.isPresent()
                            && comingOfAge.isYoungerThan(country.get().consentAge(), today);
                    if (comingOfAge.isAdultOn(today) || tooYoung) {
                        violations.add(new Violation("birthMonth", OUT_OF_RANGE));
                    }
                    adultFrom = comingOfAge.adultFrom();
                }
            }
        }
        if (!violations.isEmpty()) {
            throw new InvalidInputException(violations);
        }

        String email = EmailAddress.normalize(command.email());
        // Before the password is hashed: hashing is slow on purpose, and a refused form needs no hash.
        Optional<AppUser> owner = accounts.findByEmail(email);
        if (owner.isPresent()) {
            throw takenBy(owner.get());
        }
        AppUser user = new AppUser(
                email,
                passwordEncoder.encode(command.password()),
                country.get().id(),
                ageGroup.get(),
                role.get(),
                languageId.get(),
                now,
                command.timeZone(),
                adultFrom);
        List<ConsentKind> consents = command.statisticsConsent()
                ? List.of(ConsentKind.MAIN, ConsentKind.STATISTICS)
                : List.of(ConsentKind.MAIN);
        AppUser saved;
        try {
            saved = accounts.create(user, consents, policy.id(), now);
        } catch (DataIntegrityViolationException refusedByTheDatabase) {
            // Two forms with one address at once: both pass the check above, and the database lets one in.
            Optional<AppUser> savedFirst = accounts.findByEmail(email);
            if (savedFirst.isEmpty()) {
                throw refusedByTheDatabase;
            }
            throw takenBy(savedFirst.get());
        }
        EVENTS.event(REGISTRATION, saved.getId());
        // After the account is saved: the person works at once, the letter with the link follows.
        emailConfirmation.sendLetterTo(saved);
        return SignedInUsers.current(saved);
    }

    // The owner learns about the attempt from a letter. Repeated attempts are paused: otherwise anyone could fill
    // the mailbox of the owner with such letters.
    private RefusalException takenBy(AppUser owner) {
        Optional<Duration> pause = attemptCounter.tryAttempt(AttemptKind.REGISTRATION, owner.getEmail());
        if (pause.isPresent()) {
            EVENTS.refusal(REGISTRATION, ErrorCode.TOO_MANY_ATTEMPTS, owner.getId());
            return new RefusalException(ErrorCode.TOO_MANY_ATTEMPTS, pause.get());
        }
        takenEmailNotice.sendTo(owner);
        EVENTS.refusal(REGISTRATION, ErrorCode.EMAIL_TAKEN, owner.getId());
        return new RefusalException(ErrorCode.EMAIL_TAKEN);
    }

    private static Optional<String> faultOfTheYearOfBirth(Integer year, LocalDate today) {
        if (year == null) {
            return Optional.of(NOT_NULL);
        }
        boolean possible = year >= EARLIEST_YEAR_OF_BIRTH && year <= today.getYear();
        return possible ? Optional.empty() : Optional.of(OUT_OF_RANGE);
    }

    private static Optional<String> faultOfTheMonthOfBirth(Integer month) {
        if (month == null) {
            return Optional.of(NOT_NULL);
        }
        boolean possible = month >= 1 && month <= 12;
        return possible ? Optional.empty() : Optional.of(OUT_OF_RANGE);
    }

    private static Optional<RegistrationRole> roleOf(String word) {
        for (RegistrationRole role : RegistrationRole.values()) {
            if (role.getWord().equals(word)) {
                return Optional.of(role);
            }
        }
        return Optional.empty();
    }

    private static Optional<AgeGroup> ageGroupOf(String word) {
        for (AgeGroup ageGroup : AgeGroup.values()) {
            if (ageGroup.getWord().equals(word)) {
                return Optional.of(ageGroup);
            }
        }
        return Optional.empty();
    }
}
