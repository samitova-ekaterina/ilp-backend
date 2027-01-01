package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.LevelCount;
import io.github.samitovaekaterina.ilp.materials.model.Material;
import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The materials in the database. */
public interface MaterialRepository extends Repository<Material, Long> {

    // The run whose exercises a material shows: the completed one begun last.
    String SHOWN_RUN = """
            (SELECT c.id FROM ParsingRun c
                WHERE c.material = m
                    AND c.outcome = io.github.samitovaekaterina.ilp.materials.model.ParsingOutcome.COMPLETED
                ORDER BY c.startedAt DESC, c.id DESC LIMIT 1)
            """;

    // A row of the library. The number of flags is the number of places to check.
    String ROW = """
            SELECT new io.github.samitovaekaterina.ilp.materials.model.MaterialRow(
                m.publicCode, m.name, l.name, g.code, m.courseId, m.processingStatus,
                CASE WHEN EXISTS (SELECT 1 FROM ParsingRun r WHERE r.material = m AND r.outcome IS NULL)
                    THEN TRUE ELSE FALSE END,
                (SELECT r.outcome FROM ParsingRun r WHERE r.material = m
                    ORDER BY r.startedAt DESC, r.id DESC LIMIT 1),
                m.file.sizeBytes, m.file.pageCount, m.uploadedAt,
                (SELECT COUNT(e) FROM Exercise e WHERE e.parsingRun.id =
            """ + SHOWN_RUN + """
                ),
                (SELECT COUNT(f)
            """ + FlagRepository.PLACES_ON_EXERCISES + SHOWN_RUN + """
                ) + (SELECT COUNT(f)
            """
            + FlagRepository.PLACES_ON_TASKS + SHOWN_RUN + """
                ),
                (SELECT COUNT(e) FROM Exercise e
                    WHERE e.status = io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus.APPROVED
                        AND e.excludedAt IS NULL AND e.parsingRun.id =
            """ + SHOWN_RUN + """
                ),
                CASE WHEN m.processingStatus
                            <> io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus.PROCESSING
                        AND NOT EXISTS (SELECT 1 FROM Exercise e
                            WHERE e.parsingRun.material = m
                                AND e.status = io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus.APPROVED)
                    THEN TRUE ELSE FALSE END)
            FROM Material m
            JOIN Language g ON g.id = m.studyLanguageId
            LEFT JOIN CefrLevel l ON l.id = m.cefrLevelId
            """;

    // The materials of a library: of the user, not archived, in a course of the user's own, outside one or both.
    String OWN = """
            m.ownerUserId = :ownerUserId AND m.archivedAt IS NULL
                AND ((:inCourse = TRUE AND m.courseId IS NOT NULL) OR (:outsideCourse = TRUE AND m.courseId IS NULL))
            """;

    Material save(Material material);

    Optional<Material> findById(Long id);

    // Only the number: everything else of the material is read later, under the lock of its row.
    @Query("SELECT m.id FROM Material m WHERE m.publicCode = :publicCode AND m.ownerUserId = :ownerUserId")
    Optional<Long> findOwnId(@Param("publicCode") String publicCode, @Param("ownerUserId") Long ownerUserId);

    // The row is locked until the end of the operation: every change of its exercises and flags begins with this.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Material m WHERE m.id = :id")
    Optional<Material> lockById(@Param("id") Long id);

    boolean existsByPublicCode(String publicCode);

    boolean existsByPublicCodeAndOwnerUserIdNot(String publicCode, Long ownerUserId);

    /**
     * Finds a material of the user that is not archived. The level and the language are rows of another module, joined
     * by their numbers. The last run is the one begun last. The rule "can be deleted" is written in this row alone.
     */
    @Query(ROW + " WHERE m.publicCode = :publicCode AND m.ownerUserId = :ownerUserId AND m.archivedAt IS NULL")
    Optional<MaterialRow> findOwnRow(@Param("publicCode") String publicCode, @Param("ownerUserId") Long ownerUserId);

    /**
     * Gives a page of the library by the level, up or down, the materials without a level last. Inside a level the
     * material uploaded last comes first, then the one saved last. Takes only the number and the size of the page.
     */
    @Query(ROW + " WHERE " + OWN + " ORDER BY CASE WHEN :descending = TRUE THEN -l.sortOrder ELSE l.sortOrder END"
            + " ASC NULLS LAST, m.uploadedAt DESC, m.id DESC")
    List<MaterialRow> findOwnRows(
            @Param("ownerUserId") Long ownerUserId,
            @Param("inCourse") boolean inCourse,
            @Param("outsideCourse") boolean outsideCourse,
            @Param("descending") boolean descending,
            Pageable page);

    @Query("SELECT COUNT(m) FROM Material m WHERE " + OWN)
    long countOwn(
            @Param("ownerUserId") Long ownerUserId,
            @Param("inCourse") boolean inCourse,
            @Param("outsideCourse") boolean outsideCourse);

    /** Counts the materials of a library by the level, from the lowest level up, those without a level last. */
    @Query("SELECT new io.github.samitovaekaterina.ilp.materials.model.LevelCount(l.name, COUNT(m))"
            + " FROM Material m LEFT JOIN CefrLevel l ON l.id = m.cefrLevelId WHERE " + OWN
            + " GROUP BY l.id, l.name, l.sortOrder ORDER BY l.sortOrder ASC NULLS LAST")
    List<LevelCount> countOwnByLevel(
            @Param("ownerUserId") Long ownerUserId,
            @Param("inCourse") boolean inCourse,
            @Param("outsideCourse") boolean outsideCourse);
}
