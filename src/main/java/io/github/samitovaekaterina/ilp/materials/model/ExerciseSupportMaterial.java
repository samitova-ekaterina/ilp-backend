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

/** An exercise that rests on a supporting material of the same run of parsing. */
@Entity
@Table(schema = "core", name = "exercise_support_material")
public class ExerciseSupportMaterial implements Persistable<ExerciseSupportMaterial.Key> {

    /** The key of the link: the numbers of the two rows it joins. */
    @Embeddable
    public record Key(
            @Column(name = "exercise_id") Long exerciseId,
            @Column(name = "support_material_id") Long supportMaterialId) implements Serializable {}

    @EmbeddedId
    private Key id;

    @MapsId("exerciseId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exercise_id", nullable = false)
    private Exercise exercise;

    @MapsId("supportMaterialId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "support_material_id", nullable = false)
    private SupportMaterial supportMaterial;

    // Repeated from both rows: with it the database refuses a link across two runs.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "parsing_run_id", nullable = false)
    private ParsingRun parsingRun;

    // The key is known before saving, so Spring Data cannot tell a new link by an empty key as it does elsewhere.
    @Transient
    private boolean isNew = true;

    protected ExerciseSupportMaterial() {}

    /** Creates a link. Refuses a row that is not saved yet, because the key is made of the numbers of both rows. */
    public ExerciseSupportMaterial(Exercise exercise, SupportMaterial supportMaterial) {
        this.id = new Key(
                Objects.requireNonNull(exercise.getId(), "The exercise is not saved"),
                Objects.requireNonNull(supportMaterial.getId(), "The supporting material is not saved"));
        this.exercise = exercise;
        this.supportMaterial = supportMaterial;
        this.parsingRun = exercise.getParsingRun();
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

    public SupportMaterial getSupportMaterial() {
        return supportMaterial;
    }

    public ParsingRun getParsingRun() {
        return parsingRun;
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
        return other instanceof ExerciseSupportMaterial link
                && hasRow(this)
                && hasRow(link)
                && getId().equals(link.getId());
    }

    @Override
    @SuppressWarnings("java:S8947")
    public final int hashCode() {
        return getId().hashCode();
    }

    // Hibernate makes a stand-in object only for a row, and asking the object itself would load that row.
    private static boolean hasRow(ExerciseSupportMaterial link) {
        return link instanceof HibernateProxy || !link.isNew();
    }
}
