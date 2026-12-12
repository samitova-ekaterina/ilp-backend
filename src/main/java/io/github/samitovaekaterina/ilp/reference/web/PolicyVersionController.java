package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.reference.service.PolicyVersionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The version of the policy in force: a person consents to it at registration. */
@RestController
@RequestMapping("/api/v1/policy-versions")
public class PolicyVersionController {

    private final PolicyVersionService policyVersionService;

    public PolicyVersionController(PolicyVersionService policyVersionService) {
        this.policyVersionService = policyVersionService;
    }

    @GetMapping("/current")
    public PolicyVersionResponse findCurrent() {
        return PolicyVersionResponse.from(policyVersionService.findCurrent());
    }
}
