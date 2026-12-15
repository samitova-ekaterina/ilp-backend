package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.reference.service.PolicyVersionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The version of the policy in force: a user consents to it at registration. */
@RestController
@Tag(name = "Policy versions")
@RequestMapping("/api/v1/policy-versions")
public class PolicyVersionController {

    private final PolicyVersionService policyVersionService;

    public PolicyVersionController(PolicyVersionService policyVersionService) {
        this.policyVersionService = policyVersionService;
    }

    @GetMapping("/current")
    @Refuses({})
    @Operation(
            summary = "Show the policy version in force",
            description = "The version in force on the present day by UTC. Its number is sent at registration as "
                    + "acceptedPolicyVersion.")
    public PolicyVersionResponse findCurrent() {
        return PolicyVersionResponse.from(policyVersionService.findCurrent());
    }
}
