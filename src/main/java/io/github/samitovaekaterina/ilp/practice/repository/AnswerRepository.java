package io.github.samitovaekaterina.ilp.practice.repository;

import io.github.samitovaekaterina.ilp.practice.model.Answer;
import java.util.Collection;
import java.util.Set;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The answers of learners in the database. */
public interface AnswerRepository extends Repository<Answer, Long> {

    @Query("SELECT DISTINCT a.taskId FROM Answer a WHERE a.learningLinkId IN :linkIds")
    Set<Long> findAnsweredTaskIds(@Param("linkIds") Collection<Long> linkIds);
}
