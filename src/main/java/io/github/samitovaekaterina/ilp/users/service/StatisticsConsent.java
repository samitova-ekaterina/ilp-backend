package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.reference.service.PolicyVersionService;
import java.time.Clock;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * The consent to the use of the own data in statistics: given and withdrawn in the settings at any moment. The same
 * answer closes the question that is asked anew when a person comes of age.
 */
@Service
public class StatisticsConsent {

    private final Accounts accounts;

    private final PolicyVersionService policyVersionService;

    private final Clock clock;

    public StatisticsConsent(Accounts accounts, PolicyVersionService policyVersionService, Clock clock) {
        this.accounts = accounts;
        this.policyVersionService = policyVersionService;
        this.clock = clock;
    }

    /** A consent is given to the policy version in force at this moment. */
    public void answer(Long userId, boolean given) {
        Long policyVersionId = policyVersionService.findCurrentInfo().id();
        try {
            accounts.answerAboutStatistics(userId, given, policyVersionId, clock.instant());
        } catch (DataIntegrityViolationException refusedByTheDatabase) {
            // Two equal answers at once: the other request has saved the consent, and one is all a person has.
            boolean savedByAnotherRequest = given
                    && accounts.findById(userId)
                            .map(accounts::hasStatisticsConsent)
                            .orElse(false);
            if (!savedByAnotherRequest) {
                throw refusedByTheDatabase;
            }
        }
    }
}
