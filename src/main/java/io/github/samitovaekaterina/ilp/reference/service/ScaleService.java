package io.github.samitovaekaterina.ilp.reference.service;

import io.github.samitovaekaterina.ilp.reference.model.ExerciseTypeScale;
import io.github.samitovaekaterina.ilp.reference.model.RecognitionPurpose;
import io.github.samitovaekaterina.ilp.reference.model.RecognitionWord;
import io.github.samitovaekaterina.ilp.reference.model.Scale;
import io.github.samitovaekaterina.ilp.reference.repository.ExerciseTypeScaleRepository;
import io.github.samitovaekaterina.ilp.reference.repository.RecognitionWordRepository;
import io.github.samitovaekaterina.ilp.reference.repository.ScaleRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The skill scales and what the catalogue says of the scales of exercises, read only. */
@Service
@Transactional(readOnly = true)
public class ScaleService {

    private final ScaleRepository scaleRepository;
    private final ExerciseTypeScaleRepository exerciseTypeScaleRepository;
    private final RecognitionWordRepository recognitionWordRepository;

    public ScaleService(
            ScaleRepository scaleRepository,
            ExerciseTypeScaleRepository exerciseTypeScaleRepository,
            RecognitionWordRepository recognitionWordRepository) {
        this.scaleRepository = scaleRepository;
        this.exerciseTypeScaleRepository = exerciseTypeScaleRepository;
        this.recognitionWordRepository = recognitionWordRepository;
    }

    public List<ScaleInfo> findAll() {
        return scaleRepository.findAll().stream().map(ScaleService::infoOf).toList();
    }

    public Map<Long, Set<ScaleInfo>> findScalesByExerciseTypeId() {
        return exerciseTypeScaleRepository.findAllWithScales().stream()
                .collect(Collectors.collectingAndThen(
                        Collectors.groupingBy(
                                ExerciseTypeScale::getExerciseTypeId,
                                Collectors.mapping(
                                        row -> infoOf(row.getScale()),
                                        Collectors.collectingAndThen(Collectors.toSet(), Set::copyOf))),
                        Map::copyOf));
    }

    public ScaleWords findScaleWords(Long languageId) {
        List<RecognitionWord> words = recognitionWordRepository.findWithScalesByLanguageAndPurposes(
                languageId, List.of(RecognitionPurpose.SCALE_NAMED, RecognitionPurpose.GRAMMAR_CONSTRUCTION));
        return new ScaleWords(
                words.stream()
                        .filter(word -> word.getPurpose() == RecognitionPurpose.SCALE_NAMED)
                        .collect(Collectors.toMap(RecognitionWord::getPhrase, word -> infoOf(word.getScale()))),
                words.stream()
                        .filter(word -> word.getPurpose() == RecognitionPurpose.GRAMMAR_CONSTRUCTION)
                        .map(RecognitionWord::getPhrase)
                        .collect(Collectors.toSet()));
    }

    private static ScaleInfo infoOf(Scale scale) {
        return new ScaleInfo(scale.getId(), scale.getCode());
    }
}
