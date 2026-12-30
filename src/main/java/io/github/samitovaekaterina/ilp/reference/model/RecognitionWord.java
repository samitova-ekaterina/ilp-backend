package io.github.samitovaekaterina.ilp.reference.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** A word or a phrase of a language by which parsing recognises a place in a document. */
@Entity
@Immutable
@Table(schema = "core", name = "recognition_word")
public class RecognitionWord extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "language_id", nullable = false)
    private Language language;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RecognitionPurpose purpose;

    @Column(nullable = false)
    private String phrase;

    // Filled only for a word that names a scale.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "scale_id")
    private Scale scale;

    protected RecognitionWord() {}

    public Language getLanguage() {
        return language;
    }

    public RecognitionPurpose getPurpose() {
        return purpose;
    }

    public String getPhrase() {
        return phrase;
    }

    public Scale getScale() {
        return scale;
    }
}
