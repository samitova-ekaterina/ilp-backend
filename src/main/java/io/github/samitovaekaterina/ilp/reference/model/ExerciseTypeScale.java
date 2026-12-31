package io.github.samitovaekaterina.ilp.reference.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.io.Serializable;
import org.hibernate.annotations.Immutable;

/** A scale that an exercise of a type trains by the type alone, before its instruction is read. */
@Entity
@Immutable
@Table(schema = "core", name = "exercise_type_scale")
public class ExerciseTypeScale {

    /** The key of the row: the numbers of the type and of the scale. */
    @Embeddable
    public record Key(
            @Column(name = "exercise_type_id") Long exerciseTypeId,
            @Column(name = "scale_id") Long scaleId) implements Serializable {}

    @EmbeddedId
    private Key id;

    @MapsId("scaleId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "scale_id", nullable = false)
    private Scale scale;

    protected ExerciseTypeScale() {}

    public Long getExerciseTypeId() {
        return id.exerciseTypeId();
    }

    public Scale getScale() {
        return scale;
    }
}
