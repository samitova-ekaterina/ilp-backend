package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.Material;
import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The materials in the database. */
public interface MaterialRepository extends Repository<Material, Long> {

    Material save(Material material);

    Optional<Material> findById(Long id);

    boolean existsByPublicCode(String publicCode);

    boolean existsByPublicCodeAndOwnerUserIdNot(String publicCode, Long ownerUserId);

    /**
     * Finds a material of the user that is not archived. The level and the language are rows of another module, joined
     * by their numbers. The last run is the one begun last.
     */
    @Query("""
            SELECT new io.github.samitovaekaterina.ilp.materials.model.MaterialRow(
                m.publicCode, m.name, l.name, g.code, m.courseId, m.processingStatus,
                CASE WHEN EXISTS (SELECT 1 FROM ParsingRun r WHERE r.material = m AND r.outcome IS NULL)
                    THEN TRUE ELSE FALSE END,
                (SELECT r.outcome FROM ParsingRun r WHERE r.material = m
                    ORDER BY r.startedAt DESC, r.id DESC LIMIT 1),
                m.file.sizeBytes, m.file.pageCount, m.uploadedAt)
            FROM Material m
            JOIN Language g ON g.id = m.studyLanguageId
            LEFT JOIN CefrLevel l ON l.id = m.cefrLevelId
            WHERE m.publicCode = :publicCode AND m.ownerUserId = :ownerUserId AND m.archivedAt IS NULL
            """)
    Optional<MaterialRow> findOwnRow(@Param("publicCode") String publicCode, @Param("ownerUserId") Long ownerUserId);
}
