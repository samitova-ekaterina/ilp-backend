package io.github.samitovaekaterina.ilp.materials.model;

import io.github.samitovaekaterina.ilp.common.json.FrozenJson;
import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.util.Assert;

/** An exercise that parsing found in a material; it consists of tasks. */
@Entity
@Table(schema = "core", name = "exercise")
public class Exercise extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "parsing_run_id", nullable = false)
    private ParsingRun parsingRun;

    // The type is a row of another module, referred to by its number; empty when the type was not recognised.
    @Column(name = "exercise_type_id")
    private Long exerciseTypeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ExerciseStatus status;

    @Embedded
    private ExerciseHeading heading;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "shared_body")
    private Map<String, Object> sharedBody;

    @Column(name = "source_page", nullable = false)
    private int sourcePage;

    @Column(name = "excluded_at")
    private Instant excludedAt;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "public_code", nullable = false, unique = true)
    private String publicCode;

    protected Exercise() {}

    /** Creates a draft and keeps a copy of the shared body. Expects one checked against the schema of the type. */
    public Exercise(
            ParsingRun parsingRun,
            Long exerciseTypeId,
            ExerciseHeading heading,
            Map<String, Object> sharedBody,
            int sourcePage,
            String publicCode) {
        this.parsingRun = parsingRun;
        this.exerciseTypeId = exerciseTypeId;
        this.heading = heading;
        this.sharedBody = FrozenJson.copyOf(sharedBody);
        this.sourcePage = sourcePage;
        this.publicCode = publicCode;
        this.status = ExerciseStatus.DRAFT;
    }

    /**
     * Approves a draft. Refuses an exercise that is approved already, has no type or is excluded. Expects the scales of
     * the exercise to be written in the same transaction.
     */
    public void approve() {
        Assert.state(
                status == ExerciseStatus.DRAFT && exerciseTypeId != null && excludedAt == null,
                "Only a draft with a type that is not excluded can be approved");
        this.status = ExerciseStatus.APPROVED;
    }

    /** Takes the exercise out of its material and leaves its status. Refuses one that is excluded already. */
    public void exclude(Instant at) {
        Assert.state(excludedAt == null, "The exercise is excluded already");
        this.excludedAt = at;
    }

    /** Returns an excluded exercise to its material with the status it had. Changes nothing in one not excluded. */
    public void restore() {
        this.excludedAt = null;
    }

    public ParsingRun getParsingRun() {
        return parsingRun;
    }

    public Long getExerciseTypeId() {
        return exerciseTypeId;
    }

    public ExerciseStatus getStatus() {
        return status;
    }

    public ExerciseHeading getHeading() {
        return heading;
    }

    public Map<String, Object> getSharedBody() {
        return FrozenJson.copyOf(sharedBody);
    }

    public int getSourcePage() {
        return sourcePage;
    }

    public Instant getExcludedAt() {
        return excludedAt;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public String getPublicCode() {
        return publicCode;
    }
}
