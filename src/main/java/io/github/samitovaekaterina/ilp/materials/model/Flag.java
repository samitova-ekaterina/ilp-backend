package io.github.samitovaekaterina.ilp.materials.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import org.springframework.util.Assert;

/** A doubtful place in a task or an exercise that the author of the material must confirm or correct. */
@Entity
@Table(schema = "core", name = "flag")
public class Flag extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_id")
    private Task task;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exercise_id")
    private Exercise exercise;

    @Column(name = "place_in_task")
    private String placeInTask;

    // Rows of other modules are referred to by their numbers, not by their table classes.
    @Column(name = "flag_reason_id", nullable = false)
    private Long flagReasonId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FlagStatus status;

    @Column(name = "original_value")
    private String originalValue;

    // Empty for a flag that parsing placed.
    @Column(name = "placed_by_user_id")
    private Long placedByUserId;

    @Column(name = "placed_at", nullable = false)
    private Instant placedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "public_code", nullable = false, unique = true)
    private String publicCode;

    protected Flag() {}

    /**
     * Creates a flag of parsing on a task. The place is the id of a part of its body, or null for all of it. The value
     * is what the document gives for this place and parsing could not use, or null.
     */
    public static Flag onTask(
            Task task,
            String placeInTask,
            String originalValue,
            Long flagReasonId,
            String publicCode,
            Instant placedAt) {
        Assert.notNull(task, "A flag has no task");
        Flag flag = new Flag(flagReasonId, publicCode, placedAt);
        flag.task = task;
        flag.placeInTask = placeInTask;
        flag.originalValue = originalValue;
        return flag;
    }

    /** Creates a flag of parsing on an exercise. The value is what the document gives and no task took, or null. */
    public static Flag onExercise(
            Exercise exercise, String originalValue, Long flagReasonId, String publicCode, Instant placedAt) {
        Assert.notNull(exercise, "A flag has no exercise");
        Flag flag = new Flag(flagReasonId, publicCode, placedAt);
        flag.exercise = exercise;
        flag.originalValue = originalValue;
        return flag;
    }

    /**
     * Creates the closed flag of an answer that the author corrected though nothing was flagged there. It keeps the
     * answer given before the correction, or null when there was none.
     */
    public static Flag ofCorrection(
            Task task,
            String placeInTask,
            String earlierAnswer,
            Long flagReasonId,
            Long authorId,
            String publicCode,
            Instant correctedAt) {
        Flag flag = onTask(task, placeInTask, earlierAnswer, flagReasonId, publicCode, correctedAt);
        flag.placedByUserId = authorId;
        flag.status = FlagStatus.CORRECTED;
        flag.closedAt = correctedAt;
        return flag;
    }

    private Flag(Long flagReasonId, String publicCode, Instant placedAt) {
        this.flagReasonId = flagReasonId;
        this.publicCode = publicCode;
        this.placedAt = placedAt;
        this.status = FlagStatus.PENDING;
    }

    /** Closes a pending flag, as the place is right. Refuses a flag that is closed already. */
    public void confirm(Instant confirmedAt) {
        Assert.state(status == FlagStatus.PENDING, "Only a pending flag can be confirmed");
        this.status = FlagStatus.CONFIRMED;
        this.closedAt = confirmedAt;
    }

    /**
     * Marks the place as corrected. Keeps the earlier answer, or null for none, unless parsing has left a value here.
     * Refuses a flag that is marked so already, as the value kept is the one before the first correction.
     */
    public void correct(String earlierAnswer, Instant correctedAt) {
        Assert.state(status != FlagStatus.CORRECTED, "The place is corrected already");
        if (originalValue == null) {
            this.originalValue = earlierAnswer;
        }
        this.status = FlagStatus.CORRECTED;
        this.closedAt = correctedAt;
    }

    public Task getTask() {
        return task;
    }

    public Exercise getExercise() {
        return exercise;
    }

    public String getPlaceInTask() {
        return placeInTask;
    }

    public Long getFlagReasonId() {
        return flagReasonId;
    }

    public FlagStatus getStatus() {
        return status;
    }

    public String getOriginalValue() {
        return originalValue;
    }

    public Long getPlacedByUserId() {
        return placedByUserId;
    }

    public Instant getPlacedAt() {
        return placedAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public String getPublicCode() {
        return publicCode;
    }
}
