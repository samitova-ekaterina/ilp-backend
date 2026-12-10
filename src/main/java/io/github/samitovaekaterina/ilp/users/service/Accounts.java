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
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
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

    /** A new account: the user and the consents. */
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
     * Moves a person who has come of age to the adult group. The statistics consent given before is withdrawn: it is
     * asked anew. The row is read again inside the operation, so a second request with the same aim changes nothing.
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
     * Replaces the address of an account while it is not confirmed; the address is expected in the form it is
     * stored in. The row is read again inside the operation: an address confirmed in the meantime is not replaced.
     * What is handed over is done in the same operation, before the address is replaced: both are done or neither.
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

    /** Tells whether the statistics consent of the user is in force now. */
    @Transactional(readOnly = true)
    public boolean hasStatisticsConsent(AppUser user) {
        return consentRepository.existsByAppUserAndConsentKindAndWithdrawnAtIsNull(user, ConsentKind.STATISTICS);
    }

    /**
     * Records the answer about the statistics consent: "yes" gives it unless it is in force already, "no" withdraws
     * the one in force and keeps its row as history. Either answer closes the repeated question.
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

    /** Changes the name, the language of the screen and the time zone; what is null stays as it is. */
    @Transactional
    public void changeProfile(
            Long userId, String sessionMark, String displayName, Long interfaceLanguageId, String timeZone) {
        AppUser user = signedIn(userId, sessionMark);
        if (displayName != null) {
            user.rename(displayName);
        }
        if (interfaceLanguageId != null) {
            user.changeInterfaceLanguage(interfaceLanguageId);
        }
        if (timeZone != null) {
            user.changeTimeZone(timeZone);
        }
    }

    /** Marks an adult as teaching; a person from the 14-17 group may not teach. */
    @Transactional
    public AppUser startTeaching(Long userId, String sessionMark) {
        AppUser user = signedIn(userId, sessionMark);
        if (user.getAgeGroup() != AgeGroup.ADULT) {
            throw new RefusalException(ErrorCode.FORBIDDEN);
        }
        user.startTeaching();
        return user;
    }

    /** Replaces the password of the person of the session; the other sessions are the business of the caller. */
    @Transactional
    public AppUser changePassword(Long userId, String sessionMark, String passwordHash) {
        AppUser user = signedIn(userId, sessionMark);
        user.changePasswordHash(passwordHash);
        return user;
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
     * Replaces the hash of the password at a sign-in when the account still has the hash the typed password was
     * checked against, and returns the account as it is now; empty when it has not: a password set in the meantime is
     * not written over. The account is named by its number, not by its address: an address can be corrected, and then
     * it may belong to someone else.
     */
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
