package io.github.samitovaekaterina.ilp.reference.service;

import io.github.samitovaekaterina.ilp.reference.model.Language;
import io.github.samitovaekaterina.ilp.reference.repository.LanguageRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class LanguageService {

    private final LanguageRepository languageRepository;

    public LanguageService(LanguageRepository languageRepository) {
        this.languageRepository = languageRepository;
    }

    public List<Language> findAll() {
        return languageRepository.findAllByOrderByNameAsc();
    }

    /** For another module: the number of the row of the language with this code. */
    public Optional<Long> findIdByCode(String code) {
        return languageRepository.findByCode(code).map(Language::getId);
    }

    /** For another module: the code of the language in the row with this number. */
    public Optional<String> findCodeById(Long id) {
        return languageRepository.findById(id).map(Language::getCode);
    }
}
