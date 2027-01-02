package io.github.samitovaekaterina.ilp.practice.service;

import io.github.samitovaekaterina.ilp.groups.service.LearningLinks;
import io.github.samitovaekaterina.ilp.groups.service.SelfDirectedLink;
import io.github.samitovaekaterina.ilp.materials.service.StudyTask;
import io.github.samitovaekaterina.ilp.materials.service.StudyTasks;
import io.github.samitovaekaterina.ilp.practice.repository.AnswerRepository;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Chooses the task a learner answers next, and tells whether a task chosen before may still be answered. */
@Component
class NextTask {

    private final LearningLinks links;

    private final StudyTasks tasks;

    private final AnswerRepository answers;

    NextTask(LearningLinks links, StudyTasks tasks, AnswerRepository answers) {
        this.links = links;
        this.tasks = tasks;
        this.answers = answers;
    }

    /** Gives the first task, in the order of study, that the learner has not answered, or nothing. */
    Optional<Choice> of(Long learnerId) {
        // A course belongs to one link, so its tasks are answered by that link.
        Map<Long, Long> linksOfCourses = links.openSelfDirectedLinks(learnerId).stream()
                .collect(Collectors.toMap(SelfDirectedLink::courseId, SelfDirectedLink::linkId));
        if (linksOfCourses.isEmpty()) {
            return Optional.empty();
        }
        Set<Long> answered = answers.findAnsweredTaskIds(linksOfCourses.values());
        // The stream reads one task as a whole, and the next one only when a change just now has made this one unfit.
        return tasks.inOrder(linksOfCourses.keySet(), TaskViews.SHOWN_TYPES).stream()
                .filter(task -> !answered.contains(task.taskId()))
                .filter(task -> TaskViews.hasPartsToCheck(task.body()))
                .flatMap(task -> whole(task.taskId(), task.courseId())
                        .map(whole -> new Choice(linksOfCourses.get(task.courseId()), task.taskId(), whole))
                        .stream())
                .findFirst();
    }

    /** Gives a task chosen before, or nothing when the learner may not answer it any more. */
    Optional<StudyTask> stillOpen(Long learnerId, Long linkId, Long taskId) {
        return links.openSelfDirectedLinks(learnerId).stream()
                .filter(link -> link.linkId().equals(linkId))
                .findFirst()
                .flatMap(link -> whole(taskId, link.courseId()));
    }

    // Judged by the body that is given out: a correction saved since the first reading may have changed it.
    private Optional<StudyTask> whole(Long taskId, Long courseId) {
        return tasks.find(taskId, courseId, TaskViews.SHOWN_TYPES)
                .filter(task -> TaskViews.hasPartsToCheck(task.body()));
    }

    /** A chosen task with the numbers of its row and of the learning link it is answered in. */
    record Choice(Long linkId, Long taskId, StudyTask task) {}
}
