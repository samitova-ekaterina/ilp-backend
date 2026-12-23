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
import java.util.Collections;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One run of parsing a material into exercises; a run without an outcome is still going. */
@Entity
@Table(schema = "core", name = "parsing_run")
public class ParsingRun extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "material_id", nullable = false)
    private Material material;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Enumerated(EnumType.STRING)
    private ParsingOutcome outcome;

    // An array column: the list is read and written only as a whole, together with the run.
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "pages_without_text")
    private List<Integer> pagesWithoutText;

    protected ParsingRun() {}

    public ParsingRun(Material material, Instant startedAt) {
        this.material = material;
        this.startedAt = startedAt;
    }

    public Material getMaterial() {
        return material;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public ParsingOutcome getOutcome() {
        return outcome;
    }

    public List<Integer> getPagesWithoutText() {
        return pagesWithoutText == null ? null : Collections.unmodifiableList(pagesWithoutText);
    }
}
