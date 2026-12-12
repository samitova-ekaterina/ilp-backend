package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Where the links from letters lead and how long they work. */
@ConfigurationProperties("ilp.links")
public record LinkSettings(String screenAddress, Duration emailConfirmationLifetime, Duration passwordResetLifetime) {

    public boolean hasScreenAddress() {
        return screenAddress != null && !screenAddress.isBlank();
    }

    public Duration lifetimeOf(LinkPurpose purpose) {
        return switch (purpose) {
            case EMAIL_CONFIRMATION -> emailConfirmationLifetime;
            case PASSWORD_RESET -> passwordResetLifetime;
        };
    }

    public String linkTo(String path, String value) {
        String address = screenAddress.strip();
        while (address.endsWith("/")) {
            address = address.substring(0, address.length() - 1);
        }
        // After the "#" sign: that part of an address is not sent to a server and reaches no log.
        return address + path + "#" + value;
    }
}
