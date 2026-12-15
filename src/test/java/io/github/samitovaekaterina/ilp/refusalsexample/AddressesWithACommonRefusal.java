package io.github.samitovaekaterina.ilp.refusalsexample;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;

/** Two example addresses: one names only its own refusals, the other a common one, and the rule must name it. */
public class AddressesWithACommonRefusal {

    @PutMapping("/example/own")
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.TOO_MANY_ATTEMPTS})
    public void namesOnlyItsOwnRefusals() {}

    @DeleteMapping("/example/common")
    @Refuses({ErrorCode.NOT_FOUND, ErrorCode.CSRF})
    public void namesTheTokenRefusal() {}
}
