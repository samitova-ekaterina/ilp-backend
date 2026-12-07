package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.Consent;
import io.github.samitovaekaterina.ilp.users.model.ConsentKind;
import io.github.samitovaekaterina.ilp.users.repository.AppUserRepository;
import io.github.samitovaekaterina.ilp.users.repository.ConsentRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The accounts in the database. Every method is one short operation: all of it is done or nothing. */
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
    public void moveToAdults(String email, Instant moment) {
        Optional<AppUser> user = appUserRepository.findByEmail(email);
        if (user.isPresent() && user.get().getAdultFrom() != null) {
            user.get().becomeAdult();
            consentRepository.withdraw(user.get(), ConsentKind.STATISTICS, moment);
        }
    }

    /**
     * Replaces the address of an account while it is not confirmed; the address is expected in the form it is
     * stored in. The row is read again inside the operation: an address confirmed in the meantime is not replaced.
     */
    @Transactional
    public AppUser correctEmail(Long userId, String email) {
        // A session may outlive its account by a moment; such a person is not signed in any more.
        AppUser user =
                appUserRepository.findById(userId).orElseThrow(() -> new RefusalException(ErrorCode.UNAUTHENTICATED));
        if (user.isEmailConfirmed()) {
            throw new RefusalException(ErrorCode.EMAIL_ALREADY_CONFIRMED);
        }
        Optional<AppUser> owner = appUserRepository.findByEmail(email);
        if (owner.isPresent() && !owner.get().getId().equals(userId)) {
            throw new RefusalException(ErrorCode.EMAIL_TAKEN);
        }
        user.correctEmail(email);
        return user;
    }

    /** The row is read again inside the operation: nothing changed by another request in the meantime is lost. */
    @Transactional
    public void replacePasswordHash(String email, String passwordHash) {
        appUserRepository.findByEmail(email).ifPresent(user -> user.changePasswordHash(passwordHash));
    }
}
