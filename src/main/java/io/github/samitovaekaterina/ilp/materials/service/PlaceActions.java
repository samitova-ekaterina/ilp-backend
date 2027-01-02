package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.FlagStatus;
import io.github.samitovaekaterina.ilp.materials.repository.FlagRepository;
import java.util.ArrayList;
import java.util.List;

/** The rule of the actions that a flagged place has. */
final class PlaceActions {

    private PlaceActions() {}

    // An approved exercise loses no action: the author may correct its answers too.
    static List<PlaceAction> of(PlaceState place) {
        List<PlaceAction> actions = new ArrayList<>();
        if (place.hasType() && !FlagRepository.TYPE_NOT_RECOGNIZED.equals(place.reason())) {
            // Without an answer there is nothing to confirm; on a whole exercise this reason is an extra answer.
            boolean hasNoAnswer = place.onTask() && FlagRepository.KEY_NOT_MATCHED.equals(place.reason());
            if (place.status() == FlagStatus.PENDING && !hasNoAnswer) {
                actions.add(PlaceAction.CONFIRM);
            }
            if (place.onTask()) {
                actions.add(PlaceAction.CORRECT);
            }
        }
        actions.add(PlaceAction.EXCLUDE);
        return List.copyOf(actions);
    }
}
