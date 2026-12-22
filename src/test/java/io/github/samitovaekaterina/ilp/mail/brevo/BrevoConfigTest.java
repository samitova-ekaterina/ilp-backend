package io.github.samitovaekaterina.ilp.mail.brevo;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

// The method of the configuration is called directly, the same way HibpLeakedPasswordServiceTest builds its client.
class BrevoConfigTest {

    // Generous: the first request of a run is slow, and an ordinary test must not fail by the clock.
    private static final Duration LIMIT = Duration.ofSeconds(10);

    private static final Duration SHORT_LIMIT = Duration.ofMillis(300);

    // A real HTTP server on a free port of this computer: it stands in for Brevo.
    @RegisterExtension
    static final WireMockExtension brevo = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @Test
    void theClientSendsItsRequestsToTheAddressFromTheSettings() {
        brevo.stubFor(get(urlEqualTo("/v3/account")).willReturn(aResponse().withBody("ok")));

        String answer = clientWithin(LIMIT).get().uri("/account").retrieve().body(String.class);

        assertThat(answer).isEqualTo("ok");
    }

    @Test
    void anAnswerLaterThanTheLimitIsNotWaitedFor() {
        brevo.stubFor(get(urlEqualTo("/v3/account"))
                .willReturn(aResponse().withFixedDelay(3000).withBody("ok")));
        RestClient client = clientWithin(SHORT_LIMIT);
        Instant start = Instant.now();

        assertThatThrownBy(() -> client.get().uri("/account").retrieve().body(String.class))
                .isInstanceOf(ResourceAccessException.class);
        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofMillis(2500));
    }

    @Test
    void theSettingsDoNotShowTheKeyWhenTheyArePrinted() {
        MailSettings.Brevo reached = new MailSettings.Brevo("the-api-key", "https://mail.example/v3", LIMIT, LIMIT);

        assertThat(new MailSettings("sender@example.com", "ILP", reached).toString())
                .contains("Brevo[...]")
                .doesNotContain("the-api-key");
    }

    // The limit for connecting stays long: a slow answer can be cut only by the limit for waiting for it.
    private static RestClient clientWithin(Duration limit) {
        String address = brevo.getRuntimeInfo().getHttpBaseUrl() + "/v3";
        MailSettings settings =
                new MailSettings("sender@example.com", "ILP", new MailSettings.Brevo("key", address, LIMIT, limit));
        return new BrevoConfig().brevoClient(RestClient.builder(), settings);
    }
}
