package io.github.samitovaekaterina.ilp.users.hibp;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.client.RestClient;

class HibpLeakedPasswordServiceTest {

    private static final String PASSWORD = "a quiet walk before breakfast";

    // The SHA-1 hash of the password: the service is asked with its first five characters and answers with the rest.
    private static final String HASH = "AA5594048DD818AD30D44ED353B996B0892C04A9";

    private static final String ASKED_ADDRESS = "/range/" + HASH.substring(0, 5);

    private static final String REST_OF_THE_HASH = HASH.substring(5);

    private static final String ANOTHER_REST = "0018A45C4D1DEF81644B54AB7F969B88D65";

    // Generous: the first request of a run is slow, and an ordinary test must not fail by the clock.
    private static final Duration LIMIT = Duration.ofSeconds(10);

    private static final Duration SHORT_LIMIT = Duration.ofMillis(300);

    // A real HTTP server on a free port of this computer: it stands in for Have I Been Pwned.
    @RegisterExtension
    static final WireMockExtension hibp = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @Test
    void aPasswordWhoseHashTheServiceReturnsIsLeaked() {
        hibp.stubFor(get(urlEqualTo(ASKED_ADDRESS))
                .willReturn(aResponse().withBody(ANOTHER_REST + ":3\r\n" + REST_OF_THE_HASH + ":42\r\n")));

        assertThat(serviceAt(theFakeService(), LIMIT).isLeaked(PASSWORD)).isTrue();
    }

    @Test
    void aPasswordWhoseHashTheServiceDoesNotReturnIsNotLeaked() {
        hibp.stubFor(get(urlEqualTo(ASKED_ADDRESS)).willReturn(aResponse().withBody(ANOTHER_REST + ":3\r\n")));

        assertThat(serviceAt(theFakeService(), LIMIT).isLeaked(PASSWORD)).isFalse();
        // The answer was really read: a request that failed would give the same "not leaked".
        hibp.verify(1, getRequestedFor(urlEqualTo(ASKED_ADDRESS)));
    }

    @Test
    void onlyTheFirstFiveCharactersOfTheHashLeaveTheServer() {
        hibp.stubFor(get(anyUrl()).willReturn(aResponse().withBody(ANOTHER_REST + ":3\r\n")));

        serviceAt(theFakeService(), LIMIT).isLeaked(PASSWORD);

        hibp.verify(1, getRequestedFor(urlEqualTo(ASKED_ADDRESS)));
        assertThat(hibp.getAllServeEvents()).hasSize(1);
    }

    @Test
    void noLabelOfTheMetricsCarriesThePasswordOrItsHash() {
        hibp.stubFor(get(anyUrl()).willReturn(aResponse().withBody(ANOTHER_REST + ":3\r\n")));
        SimpleMeterRegistry metrics = new SimpleMeterRegistry();
        ObservationRegistry observations = ObservationRegistry.create();
        observations.observationConfig().observationHandler(new DefaultMeterObservationHandler(metrics));
        HibpSettings settings = new HibpSettings(theFakeService(), LIMIT, LIMIT);

        new HibpLeakedPasswordService(
                        new HibpConfig().hibpClient(RestClient.builder().observationRegistry(observations), settings))
                .isLeaked(PASSWORD);

        Timer request = metrics.get("http.client.requests").timer();
        assertThat(request.getId().getTag("uri")).isEqualTo("/range/{start of the hash}");
        assertThat(metrics.getMeters())
                .flatExtracting(meter -> meter.getId().getTags())
                .extracting(Tag::getValue)
                .noneMatch(value -> value.contains(HASH.substring(0, 5)) || value.contains(PASSWORD));
    }

    @Test
    void aServiceThatAnswersWithAnErrorCountsAsNotLeaked() {
        hibp.stubFor(get(anyUrl()).willReturn(aResponse().withStatus(503)));

        assertThat(serviceAt(theFakeService(), LIMIT).isLeaked(PASSWORD)).isFalse();
        hibp.verify(1, getRequestedFor(urlEqualTo(ASKED_ADDRESS)));
    }

    @Test
    void anUnreachableServiceCountsAsNotLeaked() throws IOException {
        String nobodyListens = "http://localhost:" + aFreePort() + "/range/";

        assertThat(serviceAt(nobodyListens, LIMIT).isLeaked(PASSWORD)).isFalse();
    }

    @Test
    void aSlowServiceIsNotWaitedForLongerThanTheLimit() {
        hibp.stubFor(get(anyUrl()).willReturn(aResponse().withFixedDelay(3000).withBody(REST_OF_THE_HASH + ":42\r\n")));
        HibpLeakedPasswordService service = serviceAt(theFakeService(), SHORT_LIMIT);
        Instant start = Instant.now();

        boolean leaked = service.isLeaked(PASSWORD);

        // The answer would say "leaked", but it comes after the limit: the service gives up long before it.
        assertThat(leaked).isFalse();
        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofMillis(2500));
    }

    private static String theFakeService() {
        return hibp.getRuntimeInfo().getHttpBaseUrl() + "/range/";
    }

    // The same way the application builds the service, only with the address and the limits of the test.
    private static HibpLeakedPasswordService serviceAt(String baseUrl, Duration limit) {
        // The limit for connecting stays long: a slow answer can be cut only by the limit for waiting for it.
        HibpSettings settings = new HibpSettings(baseUrl, LIMIT, limit);
        return new HibpLeakedPasswordService(new HibpConfig().hibpClient(RestClient.builder(), settings));
    }

    private static int aFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
