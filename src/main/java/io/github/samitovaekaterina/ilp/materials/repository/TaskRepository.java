package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.StudyTaskRow;
import io.github.samitovaekaterina.ilp.materials.model.Task;
import io.github.samitovaekaterina.ilp.materials.model.TaskNumbers;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import jakarta.persistence.QueryHint;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.hibernate.jpa.HibernateHints;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The tasks of exercises in the database. */
public interface TaskRepository extends Repository<Task, Long> {

    // The tasks t that a learner may see in courses, of exercises e whose type y is one of the named.
    String FOR_STUDY = " FROM Task t JOIN t.exercise e JOIN e.parsingRun u JOIN u.material m"
            + " JOIN ExerciseType y ON y.id = e.exerciseTypeId"
            + " WHERE m.courseId IN :courseIds AND y.code IN :typeCodes AND " + ExerciseRepository.SEEN_BY_LEARNERS;

    String STUDY_TASK = "SELECT new io.github.samitovaekaterina.ilp.materials.model.StudyTaskRow(t.id, m.courseId,"
            + " e.publicCode, y.code, NULLIF(e.heading.instruction, ''), e.sharedBody, t.numberInExercise, t.text, t.body)"
            + FOR_STUDY;

    Task save(Task task);

    Optional<Task> findById(Long id);

    /** Counts the tasks of a run without those of excluded exercises. A place on an exercise is on all its tasks. */
    @Query("SELECT new io.github.samitovaekaterina.ilp.materials.model.TaskNumbers(COUNT(t),"
            + " COUNT(CASE WHEN e.exerciseTypeId IS NULL THEN 1 END),"
            + " COUNT(CASE WHEN EXISTS (SELECT 1 FROM Flag f WHERE f.exercise = e AND " + FlagRepository.PLACE_TO_CHECK
            + ") OR EXISTS (SELECT 1 FROM Flag f WHERE f.task = t AND " + FlagRepository.PLACE_TO_CHECK
            + ") THEN 1 END))"
            + " FROM Task t JOIN t.exercise e WHERE e.parsingRun.id = :runId AND e.excludedAt IS NULL")
    TaskNumbers countTasks(@Param("runId") Long runId);

    // All of them: a condition on their flags makes the database read the tasks and the flags of every material.
    @Query(
            "SELECT new io.github.samitovaekaterina.ilp.materials.model.TaskRow(e.id, t.numberInExercise, t.text, t.body,"
                    + " t.sourcePage) FROM Task t JOIN t.exercise e WHERE e.parsingRun.id = :runId AND e.excludedAt IS NULL"
                    + " ORDER BY t.numberInExercise")
    List<TaskRow> findNotExcluded(@Param("runId") Long runId);

    @Query(
            "SELECT new io.github.samitovaekaterina.ilp.materials.model.TaskRow(t.exercise.id, t.numberInExercise,"
                    + " t.text, t.body, t.sourcePage) FROM Task t WHERE t.exercise.id = :exerciseId ORDER BY t.numberInExercise")
    List<TaskRow> findOfExercise(@Param("exerciseId") Long exerciseId);

    @Query("SELECT t FROM Task t JOIN FETCH t.exercise e" + ExerciseRepository.IN_AN_OWN_MATERIAL
            + " AND e.publicCode = :exerciseCode AND t.numberInExercise = :number")
    Optional<Task> findOwn(
            @Param("exerciseCode") String exerciseCode,
            @Param("number") int number,
            @Param("ownerUserId") Long ownerUserId);

    // The tasks of all exercises ready to approve at once, and not one query for each exercise.
    @Query("SELECT new io.github.samitovaekaterina.ilp.materials.model.TaskRow(e.id, t.numberInExercise, t.text,"
            + " t.body, t.sourcePage) FROM Task t JOIN t.exercise e WHERE e.parsingRun.id = :runId AND "
            + ExerciseRepository.READY_TO_APPROVE + " ORDER BY t.numberInExercise")
    List<TaskRow> findOfReadyExercises(@Param("runId") Long runId);

    // In portions, as most readings stop long before the last task.
    @QueryHints(@QueryHint(name = HibernateHints.HINT_FETCH_SIZE, value = "200"))
    @Query(STUDY_TASK + " ORDER BY m.uploadedAt, m.id, " + ExerciseRepository.PLACE_IN_THE_DOCUMENT
            + ", t.numberInExercise")
    Stream<StudyTaskRow> streamForStudyInOrder(
            @Param("courseIds") Collection<Long> courseIds, @Param("typeCodes") Collection<String> typeCodes);

    @Query(STUDY_TASK + " AND t.id = :id")
    Optional<StudyTaskRow> findForStudy(
            @Param("id") Long id,
            @Param("courseIds") Collection<Long> courseIds,
            @Param("typeCodes") Collection<String> typeCodes);
}
