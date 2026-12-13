package io.github.samitovaekaterina.ilp.groups.repository;

import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The groups in the database. */
public interface StudyGroupRepository extends Repository<StudyGroup, Long> {

    StudyGroup save(StudyGroup group);

    boolean existsByPublicCode(String publicCode);

    Optional<StudyGroup> findById(Long id);

    Optional<StudyGroup> findByPublicCode(String publicCode);

    List<StudyGroup> findByIdIn(Collection<Long> ids);

    Optional<StudyGroup> findByPublicCodeAndTeacherUserId(String publicCode, Long teacherUserId);

    List<StudyGroup> findByTeacherUserIdOrderByCreatedAtAscIdAsc(Long teacherUserId);

    // Only the number: the group itself is read later, under its lock, and must not be remembered from here.
    @Query("select g.id from StudyGroup g where g.publicCode = :publicCode and g.teacherUserId = :teacherUserId")
    Optional<Long> findIdByPublicCodeAndTeacherUserId(
            @Param("publicCode") String publicCode, @Param("teacherUserId") Long teacherUserId);

    // The row is locked until the end of the operation: whoever changes the group next waits and reads it anew.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from StudyGroup g where g.id = :id")
    Optional<StudyGroup> lockById(@Param("id") Long id);
}
