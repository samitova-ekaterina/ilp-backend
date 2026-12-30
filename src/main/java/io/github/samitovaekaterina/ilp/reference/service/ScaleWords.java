package io.github.samitovaekaterina.ilp.reference.service;

import java.util.Map;
import java.util.Set;

/** The words of a language that tell the scales of an exercise: names of scales and of grammatical constructions. */
public record ScaleWords(Map<String, ScaleInfo> namingAScale, Set<String> namingAConstruction) {

    public ScaleWords {
        namingAScale = Map.copyOf(namingAScale);
        namingAConstruction = Set.copyOf(namingAConstruction);
    }
}
