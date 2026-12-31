package io.github.samitovaekaterina.ilp.materials.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.io.Serializable;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;
import org.springframework.data.domain.Persistable;

/** A skill scale that an exercise trains; an exercise may train several. */
@Entity
@Table(schema = "core", name = "exercise_scale")
public class ExerciseScale implements Persistable<ExerciseScale.Key> {

    /** The key of the link: the numbers of the exercise and of the scale. */
    @Embeddable
    public record Key(
            @Column(name = "exercise_id") Long exerciseId,
            @Column(name = "scale_id") Long scaleId) implements Serializable {}

    // The scale is a row of another module, so it is here only as its number in the key.
    @EmbeddedId
    private Key id;

    @MapsId("exerciseId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exercise_id", nullable = false)
    private Exercise exercise;

    // The key is known before saving, so Spring Data cannot tell a new link by an empty key as it does elsewhere.
    @Transient
    private boolean isNew = true;

    protected ExerciseScale() {}

    /** Creates a link. Refuses an exercise that is not saved yet, because the key is made of its number. */
    public ExerciseScale(Exercise exercise, Long scaleId) {
        this.id = new Key(
                Objects.requireNonNull(exercise.getId(), "The exercise is not saved"),
                Objects.requireNonNull(scaleId, "The scale is not named"));
        this.exercise = exercise;
    }

    @Override
    public Key getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    public Exercise getExercise() {
        return exercise;
    }

    public Long getScaleId() {
        return id.scaleId();
    }

    @PostLoad
    @PostPersist
    void remember() {
        isNew = false;
    }

    // Both methods are final as in BaseEntity: a stand-in object of Hibernate answers them without loading the row.
    @Override
    @SuppressWarnings("java:S8947")
    public final boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        // The key is known before saving, so only saved links are compared by it: a new one is equal only to itself.
        return other instanceof ExerciseScale link && hasRow(this) && hasRow(link) && getId().equals(link.getId());
    }

    @Override
    @SuppressWarnings("java:S8947")
    public final int hashCode() {
        return getId().hashCode();
    }

    // Hibernate makes a stand-in object only for a row, and asking the object itself would load that row.
    private static boolean hasRow(ExerciseScale link) {
        return link instanceof HibernateProxy || !link.isNew();
    }
}
