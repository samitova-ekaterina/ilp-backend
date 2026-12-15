package io.github.samitovaekaterina.ilp.users;

import static io.github.samitovaekaterina.ilp.reference.TestCountries.country;
import static io.github.samitovaekaterina.ilp.reference.TestLanguages.language;
import static io.github.samitovaekaterina.ilp.reference.TestPolicyVersions.policyVersion;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.common.security.TestSessions;
import io.github.samitovaekaterina.ilp.common.security.UserSessions;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.mail.service.MailQueue;
import io.github.samitovaekaterina.ilp.mail.service.RecordingMailService;
import io.github.samitovaekaterina.ilp.reference.TestCountries;
import io.github.samitovaekaterina.ilp.reference.TestLanguages;
import io.github.samitovaekaterina.ilp.reference.service.CountryService;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.reference.service.PolicyVersionService;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.Consent;
import io.github.samitovaekaterina.ilp.users.model.ConsentKind;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import io.github.samitovaekaterina.ilp.users.repository.AppUserRepository;
import io.github.samitovaekaterina.ilp.users.repository.ConsentRepository;
import io.github.samitovaekaterina.ilp.users.service.Accounts;
import io.github.samitovaekaterina.ilp.users.service.CurrentPassword;
import io.github.samitovaekaterina.ilp.users.service.EmailConfirmation;
import io.github.samitovaekaterina.ilp.users.service.EmailCorrection;
import io.github.samitovaekaterina.ilp.users.service.InvitationCodeAttempts;
import io.github.samitovaekaterina.ilp.users.service.LeakedPasswordFile;
import io.github.samitovaekaterina.ilp.users.service.Learning;
import io.github.samitovaekaterina.ilp.users.service.LinkLetters;
import io.github.samitovaekaterina.ilp.users.service.LinkSettings;
import io.github.samitovaekaterina.ilp.users.service.PasswordChange;
import io.github.samitovaekaterina.ilp.users.service.PasswordChangedNotice;
import io.github.samitovaekaterina.ilp.users.service.PasswordReset;
import io.github.samitovaekaterina.ilp.users.service.PasswordRules;
import io.github.samitovaekaterina.ilp.users.service.ProfileService;
import io.github.samitovaekaterina.ilp.users.service.RegistrationCommand;
import io.github.samitovaekaterina.ilp.users.service.RegistrationService;
import io.github.samitovaekaterina.ilp.users.service.SessionAccounts;
import io.github.samitovaekaterina.ilp.users.service.StatisticsConsent;
import io.github.samitovaekaterina.ilp.users.service.TakenEmailNotice;
import io.github.samitovaekaterina.ilp.users.service.Teaching;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/** The registration service on stand-ins held in memory: for fast tests of the rules, without a database. */
public final class TestRegistration {

    public static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");

    public static final long ID_OF_THE_NEW_USER = 100;

    public static final long ID_OF_LITHUANIA = 3;

    public static final long ID_OF_RUSSIAN = 2;

    public static final long ID_OF_THE_POLICY = 5;

    public static final String GOOD_PASSWORD = "a quiet walk before breakfast";

    public static final long ID_OF_THE_OWNER = 7;

    public static final String PASSWORD_OF_THE_OWNER = "the password of the owner";

    public static final long ID_OF_ANOTHER_ACCOUNT = 8;

    /** Long enough, but the stand-in of the service of leaked passwords knows it. */
    public static final String LEAKED_PASSWORD = "a password everyone knows";

    /** For a form in which the check of the form has found nothing. */
    public static final List<Violation> NO_FAULTS_OF_THE_FORM = List.of();

    public final List<AppUser> savedUsers = new ArrayList<>();

    public final List<Consent> savedConsents = new ArrayList<>();

    /** What the stand-in was asked to withdraw: "the address, the kind of consent, the moment". */
    public final List<String> withdrawnConsents = new ArrayList<>();

    /** Set by a test: another request saves the same consent at the moment this one does. */
    public boolean anotherRequestGivesTheConsentFirst;

    /** Set by a test: the database refuses the consent for a reason other than a second consent in force. */
    public boolean theDatabaseRefusesTheConsent;

    /** Set by a test: another account saves the same address at the moment this one corrects its own. */
    public boolean anotherAccountTakesTheAddressFirst;

    /** Set by a test: the database refuses the corrected address for a reason other than a taken address. */
    public boolean theDatabaseRefusesTheCorrection;

    public final RecordingMailService letters = new RecordingMailService();

    /** The letters handed over to be sent after the answer: the ones with a link. */
    public final RecordingMailService queuedLetters = new RecordingMailService();

    public final TestLinks links = new TestLinks();

    public final TestSessions sessions = new TestSessions();

    public final TestAttempts attempts = new TestAttempts();

    public final MarkingEncoder encoder = new MarkingEncoder();

    /** Set by a test: another form with the same address is saved at the moment this one is. */
    public boolean anotherFormIsSavedFirst;

    /** Set by a test: the database refuses the account for a reason that has nothing to do with the address. */
    public boolean theDatabaseRefusesTheAccount;

    /** The numbers of the accounts whose rows were locked, in the order of the locks. */
    public final List<Long> lockedUsers = new ArrayList<>();

    /** The readings of the table of languages by every service of the registration, each named by its method. */
    public final List<String> languageReadings = new ArrayList<>();

    /** Set by a test: the work handed over to be done after the answer waits here until the test runs it. */
    public boolean preparationsWait;

    /** The work that waits, see above. */
    public final List<Runnable> waitingPreparations = new ArrayList<>();

    private final List<AppUser> usersOfOthers = new ArrayList<>();

    {
        // A lock taken by the links reads the account the way a lock of the database does: as it is at that moment.
        links.accountsById = id -> new Users().findById(id);
    }

    public RegistrationService service() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        CountryService countries =
                new CountryService(TestCountries.repositoryOf(country(ID_OF_LITHUANIA, "LT", "Lithuania", 14)));
        LanguageService languages = languages();
        PolicyVersionService policies = policies(clock);
        PasswordRules passwords = new PasswordRules(new LeakedPasswordFile(), password -> false);
        TakenEmailNotice notice = new TakenEmailNotice(TestMailTexts.source(), languages, letters);
        return new RegistrationService(
                countries,
                languages,
                policies,
                passwords,
                encoder,
                accounts(clock),
                attempts.counter(clock),
                notice,
                emailConfirmation(clock),
                clock);
    }

    /** The confirmation of the e-mail address on the same stand-ins, with the address of the front end set. */
    public EmailConfirmation emailConfirmation(Clock clock) {
        return emailConfirmation(clock, TestLinks.settings());
    }

    public EmailConfirmation emailConfirmation(Clock clock, LinkSettings settings) {
        return new EmailConfirmation(
                linkLetters(clock, settings), links.links(clock), accounts(clock), attempts.counter(clock));
    }

    /** The letters with a link on the same stand-ins: what is handed over lies in the queued letters. */
    public LinkLetters linkLetters(Clock clock, LinkSettings settings) {
        return new LinkLetters(links.links(clock), settings, TestMailTexts.source(), languages(), queue());
    }

    /** The change of a forgotten password on the same stand-ins, with the address of the front end set. */
    public PasswordReset passwordReset(Clock clock) {
        return new PasswordReset(
                accounts(clock),
                attempts.counter(clock),
                linkLetters(clock, TestLinks.settings()),
                queue(),
                links.links(clock),
                passwordsWithALeakedOne(),
                encoder,
                new UserSessions(sessions),
                passwordChangedNotice());
    }

    /** The check of the current password on the same stand-ins. */
    public CurrentPassword currentPassword(Clock clock) {
        return new CurrentPassword(attempts.counter(clock), encoder);
    }

    /** The change of the password in the settings on the same stand-ins. */
    public PasswordChange passwordChange(Clock clock) {
        return new PasswordChange(
                accounts(clock),
                currentPassword(clock),
                passwordsWithALeakedOne(),
                encoder,
                new UserSessions(sessions),
                passwordChangedNotice());
    }

    /** The correction of an address that is not confirmed, on the same stand-ins. */
    public EmailCorrection emailCorrection(Clock clock) {
        return emailCorrection(clock, TestLinks.settings());
    }

    public EmailCorrection emailCorrection(Clock clock, LinkSettings settings) {
        return new EmailCorrection(
                accounts(clock),
                currentPassword(clock),
                attempts.counter(clock),
                new UserSessions(sessions),
                emailConfirmation(clock, settings),
                links.links(clock));
    }

    // The queue of letters on a stand-in: a letter lies in the queued letters at once, a preparation runs at once.
    private MailQueue queue() {
        return new MailQueue() {
            @Override
            public void sendLater(Mail mail) {
                queuedLetters.send(mail);
            }

            @Override
            public void prepareLater(Runnable preparation) {
                if (preparationsWait) {
                    waitingPreparations.add(preparation);
                } else {
                    preparation.run();
                }
            }
        };
    }

    private static PasswordRules passwordsWithALeakedOne() {
        return new PasswordRules(new LeakedPasswordFile(), LEAKED_PASSWORD::equals);
    }

    private PasswordChangedNotice passwordChangedNotice() {
        return new PasswordChangedNotice(TestMailTexts.source(), languages(), queue());
    }

    public LanguageService languages() {
        return new LanguageService(TestLanguages.repositoryOf(
                languageReadings::add, language(1, "en", "English"), language(ID_OF_RUSSIAN, "ru", "Russian")));
    }

    /** The accounts on the same stand-ins: what the registration saves, the sign-in finds. */
    public Accounts accounts() {
        return accounts(Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /** The same accounts with the clock the moments of their changes are read from. */
    public Accounts accounts(Clock clock) {
        return new Accounts(new Users(), new Consents(), clock) {
            @Override
            public AppUser correctEmail(
                    Long userId, String sessionMark, String email, Consumer<AppUser> inTheSameOperation) {
                // What the database does at the end of the operation, when it refuses the changed row.
                if (anotherAccountTakesTheAddressFirst) {
                    anotherAccount(email);
                    throw new DataIntegrityViolationException("uq_app_user__email");
                }
                if (theDatabaseRefusesTheCorrection) {
                    throw new DataIntegrityViolationException("ck_app_user__something_else");
                }
                return super.correctEmail(userId, sessionMark, email, inTheSameOperation);
            }
        };
    }

    public ProfileService profiles() {
        return new ProfileService(accounts(), languages());
    }

    /** The answer about the statistics consent on the same stand-ins. */
    public StatisticsConsent statisticsConsent(Clock clock) {
        return new StatisticsConsent(accounts(clock), policies(clock));
    }

    private static PolicyVersionService policies(Clock clock) {
        return new PolicyVersionService(day -> Optional.of(policyVersion(ID_OF_THE_POLICY, "1.0")), clock);
    }

    /** The switch "I teach" on the same stand-ins. */
    public Teaching teaching() {
        return new Teaching(accounts(), new UserSessions(sessions));
    }

    /** The role of a learner on the same stand-ins, with the clock the moments of the changes are read from. */
    public Learning learning(Clock clock) {
        return new Learning(accounts(clock), new UserSessions(sessions));
    }

    /** The count of the codes of invitations on the counter of this registration. */
    public InvitationCodeAttempts invitationCodeAttempts(Clock clock) {
        return new InvitationCodeAttempts(attempts.counter(clock));
    }

    /**
     * The session a request of the account comes with: one more open session, let in by the sign-in data the account
     * has at this moment. A change of those data later leaves this session behind, as it leaves a real one.
     */
    public RequestSession signedIn(long userId) {
        String mark = new SessionAccounts(accounts())
                .current(userId)
                .map(SessionStart::signInMark)
                .orElseThrow();
        return new RequestSession(sessions.sessionOf(userId), mark);
    }

    /** An account that existed before the test: an adult learner with the screen in the given language. */
    public AppUser alreadyRegistered(String email, long languageId) {
        AppUser owner = new AppUser(
                email,
                MarkingEncoder.CURRENT + PASSWORD_OF_THE_OWNER,
                ID_OF_LITHUANIA,
                AgeGroup.ADULT,
                RegistrationRole.LEARNER,
                languageId,
                NOW,
                "Europe/Vilnius",
                null);
        ReflectionTestUtils.setField(owner, "id", ID_OF_THE_OWNER);
        usersOfOthers.add(owner);
        return owner;
    }

    /** One more account that existed before the test, with a number of its own. */
    public AppUser anotherAccount(String email) {
        AppUser other = alreadyRegistered(email, ID_OF_RUSSIAN);
        ReflectionTestUtils.setField(other, "id", ID_OF_ANOTHER_ACCOUNT);
        return other;
    }

    /** A form of an adult learner from Lithuania with everything in order; a test changes what it checks. */
    public static Form validForm() {
        return new Form();
    }

    /** Not real hashes: a test only has to see what went through the encoder and with which settings. */
    public static final class MarkingEncoder implements PasswordEncoder {

        /** The mark of a hash made with the current settings. */
        public static final String CURRENT = "hashed:";

        /** The mark of a hash made with weaker settings than the current ones. */
        public static final String OLD = "old:";

        public final List<String> encoded = new ArrayList<>();

        public final List<String> checkedAgainst = new ArrayList<>();

        /** Set by a test: what another request does while this one is checking a password. */
        public Runnable duringTheCheck = () -> {};

        @Override
        public String encode(CharSequence rawPassword) {
            encoded.add(rawPassword.toString());
            return CURRENT + rawPassword;
        }

        @Override
        public boolean matches(CharSequence rawPassword, String encodedPassword) {
            checkedAgainst.add(encodedPassword);
            duringTheCheck.run();
            return (CURRENT + rawPassword).equals(encodedPassword) || (OLD + rawPassword).equals(encodedPassword);
        }

        @Override
        public boolean upgradeEncoding(String encodedPassword) {
            return encodedPassword.startsWith(OLD);
        }
    }

    private final class Users implements AppUserRepository {

        @Override
        public AppUser save(AppUser user) {
            if (theDatabaseRefusesTheAccount) {
                throw new DataIntegrityViolationException("ck_app_user__something_else");
            }
            if (anotherFormIsSavedFirst) {
                // The same data stand for the row of the other form: only its address matters here.
                usersOfOthers.add(user);
                throw new DataIntegrityViolationException("uq_app_user__email");
            }
            // The database gives the number of the row when it saves; here the stand-in does.
            ReflectionTestUtils.setField(user, "id", ID_OF_THE_NEW_USER);
            savedUsers.add(user);
            return user;
        }

        @Override
        public Optional<AppUser> findByEmail(String email) {
            return Stream.concat(savedUsers.stream(), usersOfOthers.stream())
                    .filter(user -> user.getEmail().equals(email))
                    .findFirst();
        }

        @Override
        public Optional<AppUser> findById(Long id) {
            return Stream.concat(savedUsers.stream(), usersOfOthers.stream())
                    .filter(user -> id.equals(user.getId()))
                    .findFirst();
        }

        @Override
        public List<AppUser> findByIdIn(Collection<Long> ids) {
            return Stream.concat(savedUsers.stream(), usersOfOthers.stream())
                    .filter(user -> ids.contains(user.getId()))
                    .toList();
        }

        // A stand-in has no rows to lock: it remembers that the lock was asked for.
        @Override
        public Optional<AppUser> lockById(Long id) {
            lockedUsers.add(id);
            return findById(id);
        }
    }

    private final class Consents implements ConsentRepository {

        @Override
        public Consent save(Consent consent) {
            if (theDatabaseRefusesTheConsent) {
                throw new DataIntegrityViolationException("ck_consent__something_else");
            }
            if (anotherRequestGivesTheConsentFirst) {
                // The same data stand for the row of the other request, and the database refuses the second one.
                savedConsents.add(consent);
                throw new DataIntegrityViolationException("uq_consent__active");
            }
            savedConsents.add(consent);
            return consent;
        }

        @Override
        public boolean existsByAppUserAndConsentKindAndWithdrawnAtIsNull(AppUser appUser, ConsentKind consentKind) {
            return savedConsents.stream().anyMatch(consent -> isInForce(consent, appUser, consentKind));
        }

        @Override
        public int withdraw(AppUser user, ConsentKind kind, Instant moment) {
            withdrawnConsents.add(user.getEmail() + ", " + kind + ", " + moment);
            for (Consent consent : savedConsents) {
                if (isInForce(consent, user, kind)) {
                    ReflectionTestUtils.setField(consent, "withdrawnAt", moment);
                }
            }
            return 1;
        }

        // The class of the table has no getters for these fields: the code of the application does not read them.
        private boolean isInForce(Consent consent, AppUser user, ConsentKind kind) {
            return ReflectionTestUtils.getField(consent, "appUser") == user
                    && consent.getConsentKind() == kind
                    && ReflectionTestUtils.getField(consent, "withdrawnAt") == null;
        }
    }

    public static final class Form {

        public String email = "Anna.Learner@Example.com";
        public String password = GOOD_PASSWORD;
        public String countryCode = "LT";
        public String ageGroup = "adult";
        public Integer birthYear;
        public Integer birthMonth;
        public String role = "learner";
        public String acceptedPolicyVersion = "1.0";
        public boolean statisticsConsent;
        public String interfaceLanguage = "ru";
        public String timeZone = "Europe/Vilnius";

        public Form bornIn(int year, int month) {
            ageGroup = "14-17";
            birthYear = year;
            birthMonth = month;
            return this;
        }

        public RegistrationCommand toCommand() {
            return new RegistrationCommand(
                    email,
                    password,
                    countryCode,
                    ageGroup,
                    birthYear,
                    birthMonth,
                    role,
                    acceptedPolicyVersion,
                    statisticsConsent,
                    interfaceLanguage,
                    timeZone);
        }
    }
}
