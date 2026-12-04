package io.github.samitovaekaterina.ilp.reference.service;

import io.github.samitovaekaterina.ilp.reference.model.PolicyVersion;
import io.github.samitovaekaterina.ilp.reference.repository.PolicyVersionRepository;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PolicyVersionService {

    private final PolicyVersionRepository policyVersionRepository;
    private final Clock clock;

    public PolicyVersionService(PolicyVersionRepository policyVersionRepository, Clock clock) {
        this.policyVersionRepository = policyVersionRepository;
        this.clock = clock;
    }

    /** The version a new user consents to: the latest one already in force. */
    public PolicyVersion findCurrent() {
        return policyVersionRepository
                .findFirstByEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(LocalDate.now(clock))
                // A migration always adds a version, so none in force is a fault of the installation.
                .orElseThrow(() -> new IllegalStateException("No policy version is in force"));
    }

    /** For another module: the row number and the version number of the current policy. */
    public PolicyInfo findCurrentInfo() {
        PolicyVersion current = findCurrent();
        return new PolicyInfo(current.getId(), current.getVersionNumber());
    }
}
