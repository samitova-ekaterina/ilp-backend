package io.github.samitovaekaterina.ilp.users.repository;

import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.Consent;
import io.github.samitovaekaterina.ilp.users.model.ConsentKind;
import java.time.Instant;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The consents in the database: a withdrawn one stays as history. */
public interface ConsentRepository extends Repository<Consent, Long> {

    Consent save(Consent consent);

    // In force means not withdrawn: the database keeps at most one such consent of a kind for a user.
    boolean existsByAppUserAndConsentKindAndWithdrawnAtIsNull(AppUser appUser, ConsentKind consentKind);

    // Only a consent that is in force is withdrawn; the row stays as history.
    @Modifying
    @Query("update Consent c set c.withdrawnAt = :moment"
            + " where c.appUser = :user and c.consentKind = :kind and c.withdrawnAt is null")
    int withdraw(@Param("user") AppUser user, @Param("kind") ConsentKind kind, @Param("moment") Instant moment);
}
