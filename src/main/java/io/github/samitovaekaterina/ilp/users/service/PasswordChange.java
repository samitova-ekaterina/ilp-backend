package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.common.security.UserSessions;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** The change of the own password in the settings: it asks for the current one. */
@Service
public class PasswordChange {

    static final String PASSWORD_CHANGE = "password-change";

    private static final EventLog EVENTS = EventLog.of(PasswordChange.class);

    private final Accounts accounts;

    private final CurrentPassword currentPassword;

    private final PasswordRules passwordRules;

    private final PasswordEncoder passwordEncoder;

    private final UserSessions userSessions;

    private final PasswordChangedNotice passwordChangedNotice;

    public PasswordChange(
            Accounts accounts,
            CurrentPassword currentPassword,
            PasswordRules passwordRules,
            PasswordEncoder passwordEncoder,
            UserSessions userSessions,
            PasswordChangedNotice passwordChangedNotice) {
        this.accounts = accounts;
        this.currentPassword = currentPassword;
        this.passwordRules = passwordRules;
        this.passwordEncoder = passwordEncoder;
        this.userSessions = userSessions;
        this.passwordChangedNotice = passwordChangedNotice;
    }

    /**
     * Changes the password of the user in the settings. Refuses a wrong current password and a new password against the
     * rules. These faults come in one list with the faults of the form. Refuses every try during a pause. Ends the
     * other sessions of the user. Writes the event to the log and sends the owner a letter about the change in the
     * background.
     */
    public SessionStart change(
            Long userId,
            String typedCurrentPassword,
            String newPassword,
            RequestSession session,
            List<Violation> faultsOfTheForm) {
        // A session may outlive its account by a moment; such a person is not signed in any more.
        AppUser user = accounts.findById(userId).orElseThrow(() -> new RefusalException(ErrorCode.UNAUTHENTICATED));
        // Both fields are looked at before the answer: one answer names everything that is wrong in the form.
        List<Violation> faults = new ArrayList<>(faultsOfTheForm);
        // A field the check of the form has named gets no second reason: its value may be missing altogether.
        Set<String> named = faultsOfTheForm.stream().map(Violation::field).collect(Collectors.toSet());
        if (!named.contains(CurrentPassword.FIELD) && !currentPassword.fits(user, typedCurrentPassword)) {
            faults.add(CurrentPassword.FAULT);
        }
        if (!named.contains(PasswordRules.FIELD)) {
            passwordRules.violationOf(newPassword).ifPresent(faults::add);
        }
        if (!faults.isEmpty()) {
            throw new InvalidInputException(faults);
        }
        // Saved only while the account has the data the session was let in by: then the hash checked above is current.
        AppUser changed = accounts.changePassword(userId, session.signInMark(), passwordEncoder.encode(newPassword));
        EVENTS.event(PASSWORD_CHANGE, userId);
        // Whoever else is signed in with the old password, on another device, is not signed in any more.
        userSessions.closeOthers(userId, session.id());
        passwordChangedNotice.sendTo(changed);
        return SignedInUsers.current(changed);
    }
}
