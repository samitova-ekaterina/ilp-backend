package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** The data of the own account, read from the database at every request: a change is seen at once. */
@Service
public class ProfileService {

    // The name of the reason is the one the check of a form gives: the front end has one text for each.
    static final String UNKNOWN = "unknown";

    private final Accounts accounts;

    private final LanguageService languageService;

    public ProfileService(Accounts accounts, LanguageService languageService) {
        this.accounts = accounts;
        this.languageService = languageService;
    }

    /** Gives the profile of the user. Refuses a session whose account is gone. */
    // One snapshot: a change saved between the reads cannot mix the old account with a new consent, name or role.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Profile findProfile(Long userId) {
        // A session may outlive its account by a moment; such a user is not signed in any more.
        AppUser user = accounts.findById(userId).orElseThrow(() -> new RefusalException(ErrorCode.UNAUTHENTICATED));
        String language =
                languageService.findCodeById(user.getInterfaceLanguageId()).orElseThrow();
        return new Profile(
                user.getEmail(),
                user.getDisplayName(),
                SignedInUsers.of(user).roles(),
                user.getAgeGroup(),
                language,
                user.getTimeZone(),
                user.isEmailConfirmed(),
                user.isStatisticsConsentQuestionPending(),
                accounts.hasStatisticsConsent(user));
    }

    /**
     * Changes the name, the interface language and the time zone of the user. A null value was not sent and stays as it
     * is. Every fault of what was sent comes in one answer. Refuses a session whose sign-in data the account no longer
     * has and writes the refusal to the event log.
     */
    public void change(
            Long userId, RequestSession session, String displayName, String interfaceLanguage, String timeZone) {
        List<Violation> faults = new ArrayList<>();
        String name = displayName == null ? null : DisplayName.checked("displayName", displayName, faults);
        Optional<Long> languageId =
                interfaceLanguage == null ? Optional.empty() : languageService.findIdByCode(interfaceLanguage);
        if (interfaceLanguage != null && languageId.isEmpty()) {
            faults.add(new Violation("interfaceLanguage", UNKNOWN));
        }
        // The list of names, not ZoneId.of: that one also accepts an offset such as "+02:00".
        if (timeZone != null && !ZoneId.getAvailableZoneIds().contains(timeZone)) {
            faults.add(new Violation("timeZone", UNKNOWN));
        }
        if (!faults.isEmpty()) {
            throw new InvalidInputException(faults);
        }
        accounts.changeProfile(userId, session.signInMark(), name, languageId.orElse(null), timeZone);
    }
}
