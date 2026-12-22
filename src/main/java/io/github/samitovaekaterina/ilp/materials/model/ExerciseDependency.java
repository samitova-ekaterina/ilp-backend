package io.github.samitovaekaterina.ilp.materials.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** An exercise that relies on another one of the same run of parsing. */
@Entity
@Table(schema = "core", name = "exercise_dependency")
public class ExerciseDependency extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dependent_exercise_id", nullable = false)
    private Exercise dependentExercise;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prerequisite_exercise_id", nullable = false)
    private Exercise prerequisiteExercise;

    // Repeated from the exercises: with it the database refuses a dependency across two runs.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "parsing_run_id", nullable = false)
    private ParsingRun parsingRun;

    protected ExerciseDependency() {}

    public ExerciseDependency(Exercise dependentExercise, Exercise prerequisiteExercise) {
        this.dependentExercise = dependentExercise;
        this.prerequisiteExercise = prerequisiteExercise;
        this.parsingRun = dependentExercise.getParsingRun();
    }

    public Exercise getDependentExercise() {
        return dependentExercise;
    }

    public Exercise getPrerequisiteExercise() {
        return prerequisiteExercise;
    }

    public ParsingRun getParsingRun() {
        return parsingRun;
    }
}
