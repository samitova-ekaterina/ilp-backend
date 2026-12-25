package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.Language;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** The languages in the database. */
public interface LanguageRepository extends Repository<Language, Long> {

    List<Language> findAllByOrderByNameAsc();

    @Query("SELECT l FROM Language l WHERE EXISTS (SELECT w.id FROM RecognitionWord w WHERE w.language = l)"
            + " ORDER BY l.name")
    List<Language> findAllWithRecognitionWords();

    Optional<Language> findByCode(String code);

    Optional<Language> findById(Long id);

    List<Language> findByIdIn(Collection<Long> ids);
}
