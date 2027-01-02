package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.StudyTaskRow;
import io.github.samitovaekaterina.ilp.materials.repository.TaskRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Gives the tasks of courses that a learner may see: of approved exercises that are neither excluded nor archived. */
@Service
public class StudyTasks {

    private final TaskRepository tasks;

    public StudyTasks(TaskRepository tasks) {
        this.tasks = tasks;
    }

    /**
     * Gives the first fitting task of the courses whose exercise has one of the types, or nothing. The materials go by
     * the time of the upload, inside a material everything goes as in the document.
     */
    @Transactional(readOnly = true)
    public Optional<StudyTask> first(
            Collection<Long> courseIds, Collection<String> typeCodes, Predicate<StudyTask> fits) {
        // One reading for the choice and for what is shown: a change by the author comes wholly before it or after.
        try (Stream<StudyTaskRow> rows = tasks.streamForStudyInOrder(courseIds, typeCodes)) {
            return rows.map(StudyTasks::from).filter(fits).findFirst();
        }
    }

    /** Gives one task of a course by the same conditions, or nothing when a learner may not see it. */
    @Transactional(readOnly = true)
    public Optional<StudyTask> find(Long taskId, Long courseId, Collection<String> typeCodes) {
        return tasks.findForStudy(taskId, List.of(courseId), typeCodes).map(StudyTasks::from);
    }

    private static StudyTask from(StudyTaskRow row) {
        return new StudyTask(
                row.taskId(),
                row.courseId(),
                row.exerciseCode(),
                row.typeCode(),
                row.instruction(),
                row.sharedBody(),
                row.number(),
                row.text(),
                row.body());
    }
}
