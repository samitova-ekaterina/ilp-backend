package io.github.samitovaekaterina.ilp.materials.model;

import io.github.samitovaekaterina.ilp.common.json.FrozenJson;
import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One task of an exercise: the unit a learner answers. */
@Entity
@Table(schema = "core", name = "task")
public class Task extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exercise_id", nullable = false)
    private Exercise exercise;

    @Column(name = "number_in_exercise", nullable = false)
    private int numberInExercise;

    @Column(name = "task_text", nullable = false)
    private String text;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private Map<String, Object> body;

    @Column(name = "source_page", nullable = false)
    private int sourcePage;

    @Column(name = "position_on_page", nullable = false)
    private int positionOnPage;

    protected Task() {}

    /**
     * Creates a task and keeps a copy of the body. Expects a body checked against the schema of the type. A body with a
     * part whose answer was not found in the key is saved without this check.
     */
    public Task(
            Exercise exercise,
            int numberInExercise,
            String text,
            Map<String, Object> body,
            int sourcePage,
            int positionOnPage) {
        this.exercise = exercise;
        this.numberInExercise = numberInExercise;
        this.text = text;
        this.body = FrozenJson.copyOfRequired(body);
        this.sourcePage = sourcePage;
        this.positionOnPage = positionOnPage;
    }

    /**
     * Replaces the body by a corrected one and keeps a copy of it. Expects a body whose changed parts are checked against
     * the schema of the type.
     */
    public void correct(Map<String, Object> correctedBody) {
        this.body = FrozenJson.copyOfRequired(correctedBody);
    }

    public Exercise getExercise() {
        return exercise;
    }

    public int getNumberInExercise() {
        return numberInExercise;
    }

    public String getText() {
        return text;
    }

    public Map<String, Object> getBody() {
        return FrozenJson.copyOfRequired(body);
    }

    public int getSourcePage() {
        return sourcePage;
    }

    public int getPositionOnPage() {
        return positionOnPage;
    }
}
