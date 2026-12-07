package io.github.samitovaekaterina.ilp.users.hibp;

import io.github.samitovaekaterina.ilp.users.service.LeakedPasswordService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.web.authentication.password.HaveIBeenPwnedRestApiPasswordChecker;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/** Asks the service Have I Been Pwned; only the first five characters of a hash of the password leave the server. */
@Service
public class HibpLeakedPasswordService implements LeakedPasswordService {

    // Kept as a field, not as a bean: as a bean Spring Security would also apply it at every sign-in.
    private final HaveIBeenPwnedRestApiPasswordChecker checker = new HaveIBeenPwnedRestApiPasswordChecker();

    public HibpLeakedPasswordService(@Qualifier(HibpConfig.CLIENT) RestClient client) {
        checker.setRestClient(client);
    }

    @Override
    public boolean isLeaked(String password) {
        // A failed request is written to the log by the checker itself and counts as "not leaked".
        return checker.check(password).isCompromised();
    }
}
