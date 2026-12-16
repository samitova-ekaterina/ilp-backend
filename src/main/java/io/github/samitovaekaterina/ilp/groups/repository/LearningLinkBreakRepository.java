package io.github.samitovaekaterina.ilp.groups.repository;

import io.github.samitovaekaterina.ilp.groups.model.LearningLinkBreak;
import org.springframework.data.repository.Repository;

/** The breaks of learning links in the database. */
public interface LearningLinkBreakRepository extends Repository<LearningLinkBreak, Long> {

    LearningLinkBreak save(LearningLinkBreak linkBreak);
}
