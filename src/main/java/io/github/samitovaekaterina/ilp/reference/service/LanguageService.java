package io.github.samitovaekaterina.ilp.reference.service;

import io.github.samitovaekaterina.ilp.reference.model.Language;
import io.github.samitovaekaterina.ilp.reference.repository.LanguageRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The languages of the application, read only. */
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

    /** Returns the languages that have recognition words. Without them a material in the language cannot be parsed. */
    public List<StudyLanguage> findStudyLanguages() {
        return languageRepository.findAllWithRecognitionWords().stream()
                .map(language -> new StudyLanguage(language.getId(), language.getCode(), language.getName()))
                .toList();
    }

    public Optional<Long> findIdByCode(String code) {
        return languageRepository.findByCode(code).map(Language::getId);
    }

    public Optional<String> findCodeById(Long id) {
        return languageRepository.findById(id).map(Language::getCode);
    }

    public Map<Long, String> findCodesByIds(Collection<Long> ids) {
        return languageRepository.findByIdIn(ids).stream()
                .collect(Collectors.toMap(Language::getId, Language::getCode));
    }
}
