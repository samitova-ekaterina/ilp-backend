package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.repository.TaskRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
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
     * Gives all the tasks of the courses whose exercises have one of the types. The materials go by the time of the
     * upload, inside a material everything goes as in the document.
     */
    @Transactional(readOnly = true)
    public List<TaskInOrder> inOrder(Collection<Long> courseIds, Collection<String> typeCodes) {
        return tasks.findForStudyInOrder(courseIds, typeCodes).stream()
                .map(row -> new TaskInOrder(row.taskId(), row.courseId(), row.body()))
                .toList();
    }

    /** Gives one task of a course by the same conditions, or nothing when a learner may not see it. */
    @Transactional(readOnly = true)
    public Optional<StudyTask> find(Long taskId, Long courseId, Collection<String> typeCodes) {
        return tasks.findForStudy(taskId, List.of(courseId), typeCodes)
                .map(row -> new StudyTask(
                        row.exerciseCode(),
                        row.typeCode(),
                        row.instruction(),
                        row.sharedBody(),
                        row.number(),
                        row.text(),
                        row.body()));
    }
}
