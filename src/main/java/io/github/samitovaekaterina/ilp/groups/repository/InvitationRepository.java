package io.github.samitovaekaterina.ilp.groups.repository;

import io.github.samitovaekaterina.ilp.groups.model.Invitation;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The invitations to groups in the database. */
public interface InvitationRepository extends Repository<Invitation, Long> {

    Invitation save(Invitation invitation);

    boolean existsByCode(String code);

    Optional<Invitation> findByStudyGroupIdAndRevokedAtIsNull(Long studyGroupId);

    // A query, not a change of the object: Hibernate would insert the new invitation before revoking this one.
    @Modifying
    @Query("update Invitation i set i.revokedAt = :moment where i.studyGroupId = :studyGroupId and i.revokedAt is null")
    void revokeNotRevoked(@Param("studyGroupId") Long studyGroupId, @Param("moment") Instant moment);
}
