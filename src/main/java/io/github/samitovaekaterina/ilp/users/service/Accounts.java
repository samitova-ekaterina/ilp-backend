package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.Consent;
import io.github.samitovaekaterina.ilp.users.model.ConsentKind;
import io.github.samitovaekaterina.ilp.users.repository.AppUserRepository;
import io.github.samitovaekaterina.ilp.users.repository.ConsentRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The accounts in the database. Every method is one short operation: all of it is done or nothing. An operation that
 * changes an account first locks its row and reads it under the lock, so two changes of one account go one after
 * another and neither writes over what the other has saved.
 */
@Service
public class Accounts {

    private final AppUserRepository appUserRepository;

    private final ConsentRepository consentRepository;

    public Accounts(AppUserRepository appUserRepository, ConsentRepository consentRepository) {
        this.appUserRepository = appUserRepository;
        this.consentRepository = consentRepository;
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
    public void moveToAdults(Long userId, Instant moment) {
        Optional<AppUser> user = appUserRepository.lockById(userId);
        if (user.isPresent() && user.get().getAdultFrom() != null) {
            user.get().becomeAdult();
            consentRepository.withdraw(user.get(), ConsentKind.STATISTICS, moment);
        }
    }

    /**
     * Replaces the address of an account while it is not confirmed; the address is expected in the form it is
     * stored in. The row is read again inside the operation: an address confirmed in the meantime is not replaced,
     * and neither is one whose account no longer has the hash the typed password was checked against. What is handed
     * over is done in the same operation, before the address is replaced: both are done or neither.
     */
    @Transactional
    public AppUser correctEmail(Long userId, String checkedHash, String email, Consumer<AppUser> inTheSameOperation) {
        AppUser user = signedIn(userId);
        // Replaced during the check, by a letter or on another device: the session that asks is over with it.
        if (!user.getPasswordHash().equals(checkedHash)) {
            throw new RefusalException(ErrorCode.UNAUTHENTICATED);
        }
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
    public void answerAboutStatistics(Long userId, boolean given, Long policyVersionId, Instant moment) {
        AppUser user = signedIn(userId);
        if (!given) {
            consentRepository.withdraw(user, ConsentKind.STATISTICS, moment);
        } else if (!consentRepository.existsByAppUserAndConsentKindAndWithdrawnAtIsNull(user, ConsentKind.STATISTICS)) {
            consentRepository.save(new Consent(user, ConsentKind.STATISTICS, moment, policyVersionId));
        }
        user.answerTheStatisticsQuestion();
    }

    /** Changes the name, the language of the screen and the time zone; what is null stays as it is. */
    @Transactional
    public void changeProfile(Long userId, String displayName, Long interfaceLanguageId, String timeZone) {
        AppUser user = signedIn(userId);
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
    public AppUser startTeaching(Long userId) {
        AppUser user = signedIn(userId);
        if (user.getAgeGroup() != AgeGroup.ADULT) {
            throw new RefusalException(ErrorCode.FORBIDDEN);
        }
        user.startTeaching();
        return user;
    }

    // A session may outlive its account by a moment; such a person is not signed in any more.
    private AppUser signedIn(Long userId) {
        return appUserRepository.lockById(userId).orElseThrow(() -> new RefusalException(ErrorCode.UNAUTHENTICATED));
    }

    /**
     * Replaces the hash of the password when the account still has the hash the typed password was checked against,
     * and returns the account as it is now; empty when it has not: a password set in the meantime is not written
     * over. The account is named by its number, not by its address: an address can be corrected, and then it may
     * belong to someone else.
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
