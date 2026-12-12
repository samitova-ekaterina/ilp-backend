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

/** The data of the own account, read from the database at every request: a change is seen at once. */
@Service
public class ProfileService {

    static final int MAX_NAME_LENGTH = 100;

    // The names of the reasons are the ones the check of a form gives: the front end has one text for each.
    static final String NOT_BLANK = "not-blank";
    static final String SIZE = "size";
    static final String UNKNOWN = "unknown";

    private final Accounts accounts;

    private final LanguageService languageService;

    public ProfileService(Accounts accounts, LanguageService languageService) {
        this.accounts = accounts;
        this.languageService = languageService;
    }

    /** Refuses a session whose account is gone. */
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
                user.isStatisticsConsentQuestionPending(),
                accounts.hasStatisticsConsent(user));
    }

    /**
     * A null value was not sent and stays as it is; every fault of what was sent comes in one answer. A session whose
     * sign-in data the account no longer has is refused and written to the event log.
     */
    public void change(
            Long userId, RequestSession session, String displayName, String interfaceLanguage, String timeZone) {
        List<Violation> faults = new ArrayList<>();
        String name = displayName == null ? null : displayName.strip();
        if (name != null && name.isEmpty()) {
            faults.add(new Violation("displayName", NOT_BLANK));
        }
        // Counted in characters as a person sees them, not in the units Java stores a string in.
        if (name != null && name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
            faults.add(new Violation("displayName", SIZE));
        }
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
