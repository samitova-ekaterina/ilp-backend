package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.reference.service.ScaleInfo;
import io.github.samitovaekaterina.ilp.reference.service.ScaleWords;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** The reference data the rule of scales reads for one exercise. */
public record ScaleReference(Collection<ScaleInfo> scales, Set<ScaleInfo> ofType, ScaleWords words) {

    // The scales are all of them, ofType are those the type of the exercise gives, the words are of its language.
    public ScaleReference {
        Objects.requireNonNull(words);
        scales = List.copyOf(scales);
        ofType = Set.copyOf(ofType);
    }
}
