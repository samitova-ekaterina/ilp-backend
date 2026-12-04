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

/** Writes a new account to the database, the user and the consents, all of them or nothing; tells whose an address is. */
@Service
public class AccountCreation {

    private final AppUserRepository appUserRepository;

    private final ConsentRepository consentRepository;

    public AccountCreation(AppUserRepository appUserRepository, ConsentRepository consentRepository) {
        this.appUserRepository = appUserRepository;
        this.consentRepository = consentRepository;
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
}
