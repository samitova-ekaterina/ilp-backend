package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.groups.service.LearningLinks;
import io.github.samitovaekaterina.ilp.groups.service.OwnCourse;
import io.github.samitovaekaterina.ilp.materials.model.Material;
import io.github.samitovaekaterina.ilp.materials.model.MaterialFile;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.reference.service.CefrLevelInfo;
import io.github.samitovaekaterina.ilp.reference.service.StudyLanguage;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Writes materials to the database, each operation in a transaction of its own. */
@Service
public class Materials {

    private final MaterialRepository materials;

    private final LearningLinks learningLinks;

    private final RandomCodes randomCodes;

    private final ApplicationEventPublisher publisher;

    private final Clock clock;

    public Materials(
            MaterialRepository materials,
            LearningLinks learningLinks,
            RandomCodes randomCodes,
            ApplicationEventPublisher publisher,
            Clock clock) {
        this.materials = materials;
        this.learningLinks = learningLinks;
        this.randomCodes = randomCodes;
        this.publisher = publisher;
        this.clock = clock;
    }

    /**
     * Saves a material that waits for parsing, with the moment its owner confirmed the right to upload it. A material
     * for the owner alone goes into the own course in its language, which the first such material creates. Tells the
     * application about the material inside the same transaction.
     */
    @Transactional
    SavedMaterial save(
            Long ownerId,
            String name,
            MaterialFile file,
            StudyLanguage language,
            CefrLevelInfo level,
            Audience audience) {
        OwnCourse course =
                audience == Audience.SELF ? learningLinks.ownCourse(ownerId, language.id(), language.name()) : null;
        String publicCode = randomCodes.free(randomCodes::publicCode, materials::existsByPublicCode);
        // Read after the course: its creation may wait for another request of the same user.
        Material material = new Material(ownerId, name, file, language.id(), level.id(), publicCode, clock.instant());
        if (course != null) {
            material.placeInCourse(course.id());
        }
        Material saved = materials.save(material);
        publisher.publishEvent(new MaterialUploaded(saved.getId()));
        return new SavedMaterial(saved, course != null && course.created());
    }
}
