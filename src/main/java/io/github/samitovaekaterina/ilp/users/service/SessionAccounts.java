package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.security.AccountsOfSessions;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Answers the check of a session: what a session of the account should hold at this moment. */
@Service
public class SessionAccounts implements AccountsOfSessions {

    private final Accounts accounts;

    public SessionAccounts(Accounts accounts) {
        this.accounts = accounts;
    }

    @Override
    public Optional<SessionStart> current(Long userId) {
        return accounts.findById(userId).map(SignedInUsers::current);
    }
}
