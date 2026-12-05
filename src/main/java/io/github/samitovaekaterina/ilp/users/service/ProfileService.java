package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import org.springframework.stereotype.Service;

/** The data of the own account, read from the database at every request: a change is seen at once. */
@Service
public class ProfileService {

    private final Accounts accounts;

    private final LanguageService languageService;

    public ProfileService(Accounts accounts, LanguageService languageService) {
        this.accounts = accounts;
        this.languageService = languageService;
    }

    public Profile findProfile(Long userId) {
        // A session may outlive its account by a moment; such a person is not signed in any more.
        AppUser user = accounts.findById(userId).orElseThrow(() -> new RefusalException(ErrorCode.UNAUTHENTICATED));
        String language =
                languageService.findCodeById(user.getInterfaceLanguageId()).orElseThrow();
        return new Profile(
                user.getEmail(),
                user.getDisplayName(),
                language,
                user.getTimeZone(),
                user.isEmailConfirmed(),
                user.isStatisticsConsentQuestionPending());
    }
}
