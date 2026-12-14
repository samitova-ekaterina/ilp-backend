package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.Consent;
import io.github.samitovaekaterina.ilp.users.model.ConsentKind;
import io.github.samitovaekaterina.ilp.users.repository.AppUserRepository;
import io.github.samitovaekaterina.ilp.users.repository.ConsentRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The accounts in the database. Every method is one short operation: all of it is done or nothing. An operation that
 * changes an account first locks its row and reads it under the lock, so two changes of one account go one after
 * another and neither writes over what the other has saved. A change asked for in a session is saved only while the
 * account still has the sign-in data that session was let in by: the comparison is made under the same lock. The
 * moment of a change is read under the lock as well, so the history keeps the order the changes were saved in.
 */
@Service
public class Accounts {

    static final String SESSION_CHECK = "session-check";

    private static final EventLog EVENTS = EventLog.of(Accounts.class);

    private final AppUserRepository appUserRepository;

    private final ConsentRepository consentRepository;

    private final Clock clock;

    public Accounts(AppUserRepository appUserRepository, ConsentRepository consentRepository, Clock clock) {
        this.appUserRepository = appUserRepository;
        this.consentRepository = consentRepository;
        this.clock = clock;
    }

    @Transactional
    public AppUser create(AppUser user, List<ConsentKind> consents, Long policyVersionId, Instant moment) {
        AppUser saved = appUserRepository.save(user);
        for (ConsentKind kind : consents) {
            consentRepository.save(new Consent(saved, kind, moment, policyVersionId));
        }
        return saved;
    }

    /** The address is expected in the form it is stored in: see EmailAddress. */
    @Transactional(readOnly = true)
    public Optional<AppUser> findByEmail(String email) {
        return appUserRepository.findByEmail(email);
    }

    @Transactional(readOnly = true)
    public Optional<AppUser> findById(Long id) {
        return appUserRepository.findById(id);
    }

    /**
     * Gives the names of the given accounts. Returns only the accounts that exist, and an account without a name stands
     * with null.
     */
    @Transactional(readOnly = true)
    public Map<Long, String> displayNamesOf(Collection<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        appUserRepository.findByIdIn(ids).forEach(user -> names.put(user.getId(), user.getDisplayName()));
        return names;
    }

    /**
     * Also withdraws the statistics consent given before, so that it is asked anew. An adult already is left unchanged.
     */
    @Transactional
    public void moveToAdults(Long userId) {
        Optional<AppUser> user = appUserRepository.lockById(userId);
        if (user.isPresent() && user.get().getAdultFrom() != null) {
            user.get().becomeAdult();
            // Read after the wait: a consent saved by the request that held the lock is not withdrawn before it.
            consentRepository.withdraw(user.get(), ConsentKind.STATISTICS, clock.instant());
        }
    }

    /**
     * Refuses when the address is confirmed already or the new one belongs to another account; a session whose sign-in
     * data the account no longer has is refused and written to the event log. The new address is expected in the stored
     * form, and the given work is done in the same operation before the address is replaced.
     */
    @Transactional
    public AppUser correctEmail(Long userId, String sessionMark, String email, Consumer<AppUser> inTheSameOperation) {
        AppUser user = signedIn(userId, sessionMark);
        if (user.isEmailConfirmed()) {
            throw new RefusalException(ErrorCode.EMAIL_ALREADY_CONFIRMED);
        }
        Optional<AppUser> owner = appUserRepository.findByEmail(email);
        if (owner.isPresent() && !owner.get().getId().equals(userId)) {
            throw new RefusalException(ErrorCode.EMAIL_TAKEN);
        }
        inTheSameOperation.accept(user);
        user.correctEmail(email);
        return user;
    }

    @Transactional(readOnly = true)
    public boolean hasStatisticsConsent(AppUser user) {
        return consentRepository.existsByAppUserAndConsentKindAndWithdrawnAtIsNull(user, ConsentKind.STATISTICS);
    }

    /**
     * The answer true gives the consent to the given version unless one is in force, false withdraws the one in force
     * and keeps its row; either answer closes the repeated question. A session whose sign-in data the account no longer
     * has is refused and written to the event log.
     */
    @Transactional
    public void answerAboutStatistics(Long userId, String sessionMark, boolean given, Long policyVersionId) {
        AppUser user = signedIn(userId, sessionMark);
        // Read after the wait: of two answers at once the later saved one never gets the earlier moment.
        Instant moment = clock.instant();
        if (!given) {
            consentRepository.withdraw(user, ConsentKind.STATISTICS, moment);
        } else if (!consentRepository.existsByAppUserAndConsentKindAndWithdrawnAtIsNull(user, ConsentKind.STATISTICS)) {
            consentRepository.save(new Consent(user, ConsentKind.STATISTICS, moment, policyVersionId));
        }
        user.answerTheStatisticsQuestion();
    }

    /**
     * A null value leaves its field as it is. A session whose sign-in data the account no longer has is refused and
     * written to the event log.
     */
    @Transactional
    public void changeProfile(
            Long userId, String sessionMark, String displayName, Long interfaceLanguageId, String timeZone) {
        AppUser user = signedIn(userId, sessionMark);
        if (displayName != null) {
            user.changeDisplayName(displayName);
        }
        if (interfaceLanguageId != null) {
            user.changeInterfaceLanguage(interfaceLanguageId);
        }
        if (timeZone != null) {
            user.changeTimeZone(timeZone);
        }
    }

    /**
     * Saves a name sent and gives the name the account has after that. Only inside an operation of the caller, so the
     * name is kept or dropped together with what that operation saves. A name is checked by the rule of DisplayName,
     * and null leaves the name as it is. Returns null when the account has no name. Refuses a session whose sign-in
     * data the account no longer has and writes the refusal to the event log.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public String displayNameAfter(Long userId, String sessionMark, String displayName) {
        AppUser user = signedIn(userId, sessionMark);
        if (displayName != null) {
            user.changeDisplayName(displayName);
        }
        return user.getDisplayName();
    }

    /**
     * Refuses a person from the 14-17 group. A session whose sign-in data the account no longer has is refused and
     * written to the event log.
     */
    @Transactional
    public AppUser startTeaching(Long userId, String sessionMark) {
        AppUser user = signedIn(userId, sessionMark);
        if (user.getAgeGroup() != AgeGroup.ADULT) {
            throw new RefusalException(ErrorCode.FORBIDDEN);
        }
        user.startTeaching();
        return user;
    }

    /**
     * Marks the account as learning. Works as a part of the operation of the caller inside one and as an operation of
     * its own outside. Returns empty when the account learns already. Refuses a session whose sign-in data the account
     * no longer has and writes the refusal to the event log.
     */
    @Transactional
    public Optional<AppUser> startLearning(Long userId, String sessionMark) {
        AppUser user = signedIn(userId, sessionMark);
        if (user.isLearns()) {
            return Optional.empty();
        }
        user.startLearning();
        return Optional.of(user);
    }

    /**
     * The other sessions of the person are not closed here. A session whose sign-in data the account no longer has is
     * refused and written to the event log.
     */
    @Transactional
    public AppUser changePassword(Long userId, String sessionMark, String passwordHash) {
        AppUser user = signedIn(userId, sessionMark);
        user.changePasswordHash(passwordHash);
        return user;
    }

    /**
     * Confirms the e-mail address of the account. Only inside the operation that uses up the link from a letter. An
     * address confirmed earlier keeps the moment of its first confirmation. An account that is gone is left alone.
     */
    @Transactional
    void confirmEmail(Long userId) {
        Optional<AppUser> user = appUserRepository.lockById(userId);
        if (user.isPresent() && !user.get().isEmailConfirmed()) {
            // Read after the wait, as the moments of the other changes are.
            user.get().confirmEmail(clock.instant());
        }
    }

    /**
     * Replaces the password hash of the account. Only inside the operation that uses up the link from a letter. The
     * link lets the change in, so no session and no earlier hash is compared. An account that is gone is left alone.
     */
    @Transactional
    void setPasswordByLink(Long userId, String passwordHash) {
        Optional<AppUser> user = appUserRepository.lockById(userId);
        if (user.isPresent()) {
            user.get().changePasswordHash(passwordHash);
        }
    }

    // A session may outlive its account or the data it was let in by, for a moment: such a person is not signed in
    // any more. Compared under the lock, so a change another device has just saved is seen.
    private AppUser signedIn(Long userId, String sessionMark) {
        Optional<AppUser> user = appUserRepository.lockById(userId);
        if (user.isEmpty() || !SignInMark.of(user.get()).equals(sessionMark)) {
            EVENTS.refusal(SESSION_CHECK, ErrorCode.UNAUTHENTICATED, userId);
            throw new RefusalException(ErrorCode.UNAUTHENTICATED);
        }
        return user.get();
    }

    /**
     * Replaces the hash only while the account still has the one the typed password was checked against; otherwise, as
     * for an account that is gone, the answer is empty.
     */
    // By the number, not by the address: a corrected address may then belong to someone else.
    @Transactional
    public Optional<AppUser> replacePasswordHash(Long userId, String checkedHash, String passwordHash) {
        Optional<AppUser> user = appUserRepository.lockById(userId);
        if (user.isEmpty() || !user.get().getPasswordHash().equals(checkedHash)) {
            return Optional.empty();
        }
        user.get().changePasswordHash(passwordHash);
        return user;
    }
}
