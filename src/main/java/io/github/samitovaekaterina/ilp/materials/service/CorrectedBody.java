package io.github.samitovaekaterina.ilp.materials.service;

import java.util.List;
import java.util.Map;

/** The body of a task after a correction, with the changed parts in the order of the request. */
record CorrectedBody(Map<String, Object> body, List<ChangedPart> changed, boolean isEveryPartAnswered) {

    /** A changed part with its answer before the correction, or null when it had none. */
    record ChangedPart(String id, String earlierAnswer) {}
}
