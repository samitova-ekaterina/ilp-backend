package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.security.PasswordMarks;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Answers the check of a session: the mark of the password the account has at this moment. */
@Service
public class AccountPasswordMarks implements PasswordMarks {

    private final Accounts accounts;

    public AccountPasswordMarks(Accounts accounts) {
        this.accounts = accounts;
    }

    @Override
    public Optional<String> currentOf(Long userId) {
        return accounts.findById(userId).map(AppUser::getPasswordHash).map(PasswordMark::of);
    }
}
