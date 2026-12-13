package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import java.time.Duration;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** The count of the codes of invitations a signed-in person sends: codes in a row without joining bring a pause. */
@Service
public class InvitationCodeAttempts {

    private final AttemptCounter attemptCounter;

    public InvitationCodeAttempts(AttemptCounter attemptCounter) {
        this.attemptCounter = attemptCounter;
    }

    /**
     * To be called before the code is read and outside any operation: the count is saved by an operation of its own,
     * which a refusal later must not take back. While a pause is on, the answer is the time left to wait.
     */
    public Optional<Duration> count(String email) {
        return attemptCounter.tryAttempt(AttemptKind.INVITATION_CODE, email);
    }

    public void forget(String email) {
        attemptCounter.forget(AttemptKind.INVITATION_CODE, email);
    }
}
