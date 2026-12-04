package io.github.samitovaekaterina.ilp.users.service;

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

    /** The row is read again inside the operation: nothing changed by another request in the meantime is lost. */
    @Transactional
    public void replacePasswordHash(String email, String passwordHash) {
        appUserRepository.findByEmail(email).ifPresent(user -> user.changePasswordHash(passwordHash));
    }
}
