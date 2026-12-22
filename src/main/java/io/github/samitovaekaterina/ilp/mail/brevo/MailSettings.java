package io.github.samitovaekaterina.ilp.mail.brevo;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** The settings of the mail: the sender and how to reach the mail service Brevo. */
@ConfigurationProperties("ilp.mail")
public record MailSettings(String senderAddress, String senderName, Brevo brevo) {

    /** How to reach Brevo: the key, the address of its API and the time limits. */
    public record Brevo(String apiKey, String baseUrl, Duration connectTimeout, Duration readTimeout) {

        // Without the values: this text may reach the log, and it would carry the key.
        @Override
        public String toString() {
            return "Brevo[...]";
        }
    }
}
