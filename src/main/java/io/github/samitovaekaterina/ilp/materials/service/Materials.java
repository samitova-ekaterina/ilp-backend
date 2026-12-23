package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.materials.model.Material;
import io.github.samitovaekaterina.ilp.materials.model.MaterialFile;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Writes materials to the database, each operation in a transaction of its own. */
@Service
public class Materials {

    private final MaterialRepository materials;

    private final RandomCodes randomCodes;

    private final ApplicationEventPublisher publisher;

    private final Clock clock;

    public Materials(
            MaterialRepository materials, RandomCodes randomCodes, ApplicationEventPublisher publisher, Clock clock) {
        this.materials = materials;
        this.randomCodes = randomCodes;
        this.publisher = publisher;
        this.clock = clock;
    }

    /**
     * Saves a material that waits for parsing, with the moment its owner confirmed the right to upload it. Tells the
     * application about it inside the same transaction.
     */
    @Transactional
    Material save(Long ownerId, String name, MaterialFile file, Long studyLanguageId, Long cefrLevelId) {
        String publicCode = randomCodes.free(randomCodes::publicCode, materials::existsByPublicCode);
        Material saved = materials.save(
                new Material(ownerId, name, file, studyLanguageId, cefrLevelId, publicCode, clock.instant()));
        publisher.publishEvent(new MaterialUploaded(saved.getId()));
        return saved;
    }
}
