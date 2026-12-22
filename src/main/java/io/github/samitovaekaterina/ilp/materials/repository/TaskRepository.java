package io.github.samitovaekaterina.ilp.materials.repository;

import io.github.samitovaekaterina.ilp.materials.model.Task;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The tasks of exercises in the database. */
public interface TaskRepository extends Repository<Task, Long> {

    Task save(Task task);

    Optional<Task> findById(Long id);
}
