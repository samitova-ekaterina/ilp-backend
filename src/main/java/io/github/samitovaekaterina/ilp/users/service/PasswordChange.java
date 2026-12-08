package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.UserSessions;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.ArrayList;
import java.util.List;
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

    /** Changes the password; the session the request came with goes on, the other sessions of the person end. */
    public void change(Long userId, String typedCurrentPassword, String newPassword, String sessionToKeep) {
        // A session may outlive its account by a moment; such a person is not signed in any more.
        AppUser user = accounts.findById(userId).orElseThrow(() -> new RefusalException(ErrorCode.UNAUTHENTICATED));
        // Both fields are looked at before the answer: one answer names everything that is wrong in the form.
        List<Violation> faults = new ArrayList<>();
        if (!currentPassword.fits(user, typedCurrentPassword)) {
            faults.add(CurrentPassword.FAULT);
        }
        passwordRules.violationOf(newPassword).ifPresent(faults::add);
        if (!faults.isEmpty()) {
            throw new InvalidInputException(faults);
        }
        accounts.replacePasswordHash(user.getEmail(), passwordEncoder.encode(newPassword));
        EVENTS.event(PASSWORD_CHANGE, userId);
        // Whoever else is signed in with the old password, on another device, is not signed in any more.
        userSessions.closeOthers(userId, sessionToKeep);
        passwordChangedNotice.sendTo(user);
    }
}
