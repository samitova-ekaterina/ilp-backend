package io.github.samitovaekaterina.ilp.groups.repository;

import io.github.samitovaekaterina.ilp.groups.model.Course;
import org.springframework.data.repository.Repository;

/** The own courses of learners in the database. */
public interface CourseRepository extends Repository<Course, Long> {

    Course save(Course course);
}
