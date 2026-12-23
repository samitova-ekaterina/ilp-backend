package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.RecognitionWord;
import java.util.List;
import org.springframework.data.repository.Repository;

/** The words by which parsing recognises places in a document, in the database. */
public interface RecognitionWordRepository extends Repository<RecognitionWord, Long> {

    List<RecognitionWord> findAll();
}
