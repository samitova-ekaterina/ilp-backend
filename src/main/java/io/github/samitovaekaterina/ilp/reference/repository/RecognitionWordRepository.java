package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.RecognitionPurpose;
import io.github.samitovaekaterina.ilp.reference.model.RecognitionWord;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The words by which parsing recognises places in a document, in the database. */
public interface RecognitionWordRepository extends Repository<RecognitionWord, Long> {

    List<RecognitionWord> findAll();

    // The scale of a word comes in the same reading: one query, however many words the language has.
    @Query("SELECT w FROM RecognitionWord w LEFT JOIN FETCH w.scale"
            + " WHERE w.language.id = :languageId AND w.purpose IN :purposes")
    List<RecognitionWord> findWithScalesByLanguageAndPurposes(
            @Param("languageId") Long languageId, @Param("purposes") Collection<RecognitionPurpose> purposes);
}
