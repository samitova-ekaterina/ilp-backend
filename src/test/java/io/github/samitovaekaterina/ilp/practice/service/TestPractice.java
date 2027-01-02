package io.github.samitovaekaterina.ilp.practice.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.groups.TestGroups;
import io.github.samitovaekaterina.ilp.groups.model.LearningLink;
import io.github.samitovaekaterina.ilp.materials.model.StudyTaskRow;
import io.github.samitovaekaterina.ilp.materials.model.Task;
import io.github.samitovaekaterina.ilp.materials.model.TaskBodyRow;
import io.github.samitovaekaterina.ilp.materials.model.TaskNumbers;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.materials.repository.TaskRepository;
import io.github.samitovaekaterina.ilp.materials.service.StudyTasks;
import io.github.samitovaekaterina.ilp.practice.model.TaskIssue;
import io.github.samitovaekaterina.ilp.practice.repository.AnswerRepository;
import io.github.samitovaekaterina.ilp.practice.repository.TaskIssueRepository;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** The practice of one learner on stand-ins held in memory: an own course with tasks of one exercise. */
public final class TestPractice {

    public static final long LEARNER = TestRegistration.ID_OF_THE_OWNER;

    static final long COURSE = 1000;

    public static final Map<String, Object> GAP = partsWith(false);

    static final Map<String, Object> EXAMPLE = partsWith(true);

    final TestGroups groups = new TestGroups();

    final TestClock clock = groups.clock;

    final LearningLink link = groups.selfDirectedLinkOf(LEARNER, "EEEEEEEEEE");

    /** The bodies of the tasks a learner may see, by the numbers of their rows, in the order of study. */
    public final Map<Long, Map<String, Object>> tasks = new TreeMap<>();

    /** Set by a test: tasks hidden by their author after they were read in their order. */
    final Set<Long> hiddenJustNow = new HashSet<>();

    /** Set by a test: bodies corrected by their author after the tasks were read in their order. */
    final Map<Long, Map<String, Object>> correctedJustNow = new HashMap<>();

    /** The tasks read one by one: each of them is a question to the database. */
    final List<Long> readAsAWhole = new ArrayList<>();

    final Set<Long> answered = new HashSet<>();

    public final List<TaskIssue> issues = new ArrayList<>();

    /** The operations, what was asked of the rows of the issued tasks and each reading of the time, in their order. */
    final List<String> steps = new ArrayList<>();

    /** Set by a test: what happens when the row of the open task is locked, such as a change by another request. */
    Runnable atTheLock = () -> {};

    /** Set by a test: what the database answers to the next row instead of taking it. */
    RuntimeException refusalOfTheRow;

    public TestPractice() {
        clock.onEachReading(() -> steps.add("time"));
    }

    NextTask nextTask() {
        return new NextTask(groups.learningLinks(), new StudyTasks(new Tasks()), new Answers());
    }

    public Attempts attempts() {
        return new Attempts(new Issues(), nextTask(), new RandomCodes(new Random(1)), clock, new NotedTransactions());
    }

    private static Map<String, Object> partsWith(boolean isExample) {
        return Map.of("parts", List.of(Map.of("id", "g1", "key", List.of("boots"), "isExample", isExample)));
    }

    // The stand-ins hold nothing to commit or to roll back: an operation only notes where it begins and how it ends.
    private final class NotedTransactions implements PlatformTransactionManager {

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            steps.add("begin");
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            steps.add("commit");
        }

        @Override
        public void rollback(TransactionStatus status) {
            steps.add("rollback");
        }
    }

    private final class Answers implements AnswerRepository {

        @Override
        public Set<Long> findAnsweredTaskIds(Collection<Long> linkIds) {
            return linkIds.contains(link.getId()) ? answered : Set.of();
        }
    }

    private final class Issues implements TaskIssueRepository {

        @Override
        public TaskIssue save(TaskIssue issue) {
            steps.add("row");
            if (refusalOfTheRow != null) {
                throw refusalOfTheRow;
            }
            ReflectionTestUtils.setField(issue, "id", 1L + issues.size());
            issues.add(issue);
            return issue;
        }

        @Override
        public boolean existsByPublicCode(String publicCode) {
            steps.add("code");
            return issues.stream().anyMatch(issue -> issue.getPublicCode().equals(publicCode));
        }

        @Override
        public Optional<TaskIssue> findByLearnerUserIdAndClosedAtIsNull(Long learnerUserId) {
            return issues.stream()
                    .filter(issue -> issue.getLearnerUserId().equals(learnerUserId) && issue.getClosedAt() == null)
                    .findFirst();
        }

        @Override
        public Optional<Long> findIdOfTheOpen(Long learnerUserId) {
            steps.add("number");
            return findByLearnerUserIdAndClosedAtIsNull(learnerUserId).map(TaskIssue::getId);
        }

        @Override
        public Optional<TaskIssue> lockById(Long id) {
            steps.add("lock");
            atTheLock.run();
            return issues.stream().filter(issue -> issue.getId().equals(id)).findFirst();
        }
    }

    private final class Tasks implements TaskRepository {

        @Override
        public List<TaskBodyRow> findForStudyInOrder(Collection<Long> courseIds, Collection<String> typeCodes) {
            return courseIds.contains(COURSE) && typeCodes.contains("gap_bank")
                    ? tasks.entrySet().stream()
                            .map(task -> new TaskBodyRow(task.getKey(), COURSE, task.getValue()))
                            .toList()
                    : List.of();
        }

        @Override
        public Optional<StudyTaskRow> findForStudy(Long id, Collection<Long> courseIds, Collection<String> typeCodes) {
            readAsAWhole.add(id);
            return courseIds.contains(COURSE) && typeCodes.contains("gap_bank") && !hiddenJustNow.contains(id)
                    ? Optional.ofNullable(correctedJustNow.getOrDefault(id, tasks.get(id)))
                            .map(body -> new StudyTaskRow(
                                    "K7WQM2XR23", "gap_bank", "Complete.", Map.of(), id.intValue(), "My ___.", body))
                    : Optional.empty();
        }

        @Override
        public Task save(Task task) {
            throw notAsked();
        }

        @Override
        public Optional<Task> findById(Long id) {
            throw notAsked();
        }

        @Override
        public TaskNumbers countTasks(Long runId) {
            throw notAsked();
        }

        @Override
        public List<TaskRow> findNotExcluded(Long runId) {
            throw notAsked();
        }

        @Override
        public List<TaskRow> findOfExercise(Long exerciseId) {
            throw notAsked();
        }

        @Override
        public Optional<Task> findOwn(String exerciseCode, int number, Long ownerUserId) {
            throw notAsked();
        }

        @Override
        public List<TaskRow> findOfReadyExercises(Long runId) {
            throw notAsked();
        }

        private static AssertionError notAsked() {
            return new AssertionError("The practice reads tasks only as a learner sees them");
        }
    }
}
