package io.github.samitovaekaterina.ilp.refusalsexample;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

/** Two example addresses: one names its refusals, the other has no list, and the rule must name it. */
public class AddressesWithoutAList {

    @GetMapping("/example/listed")
    @Refuses({ErrorCode.NOT_FOUND})
    public void withTheList() {}

    @PostMapping("/example/unlisted")
    public void withoutAnyList() {}
}
