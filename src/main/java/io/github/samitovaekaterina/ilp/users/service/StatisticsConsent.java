package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.reference.service.PolicyVersionService;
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

    public StatisticsConsent(Accounts accounts, PolicyVersionService policyVersionService) {
        this.accounts = accounts;
        this.policyVersionService = policyVersionService;
    }

    /**
     * The answer true gives the consent to the policy version in force now unless a consent is in force already, false
     * withdraws it. A session whose sign-in data the account no longer has is refused and written to the event log.
     */
    public void answer(Long userId, RequestSession session, boolean given) {
        Long policyVersionId = policyVersionService.findCurrentInfo().id();
        try {
            accounts.answerAboutStatistics(userId, session.signInMark(), given, policyVersionId);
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
