package io.github.samitovaekaterina.ilp.materials.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.servlet.MockMvc;

// MockMvc does not read an address as the server does: what becomes of a query as a browser sends it is seen only here.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class ListParametersThroughTheServerIT extends IntegrationTestBase {

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    // A word that nothing else writes: a part of a value as a user could type it.
    private static final String TYPED = "Quillfeather";

    @Autowired
    private MockMvc mockMvc;

    @LocalServerPort
    private int port;

    private final LibraryData data = new LibraryData(asOwner());

    private TestUsers users;

    private String session;

    @BeforeEach
    void aLearnerIsSignedIn() throws Exception {
        users = new TestUsers(mockMvc, "list-parameters-through-the-server.test");
        session = users.learner("anna").getValue();
    }

    @AfterEach
    void removeTheUsersWithTheirMaterials() {
        users.removeAll();
    }

    // A percent sign that begins no encoded character, as typed into the address of a browser.
    @ParameterizedTest
    @ValueSource(
            strings = {
                "/api/v1/materials?sort=%",
                "/api/v1/materials?sort=%ZZ" + TYPED,
                "/api/v1/materials?sort=level,asc%",
                "/api/v1/materials?page=%&size=%ZZ" + TYPED,
                "/api/v1/materials?audience=%" + TYPED,
                "/api/v1/materials?sort=%C0%AF" + TYPED,
                "/api/v1/materials?%ZZ" + TYPED + "=1",
                "/api/v1/material-level-counts?audience=%ZZ" + TYPED,
                // A control character in the name of a parameter: the firewall of Spring Security refuses it.
                "/api/v1/materials?" + TYPED + "%00x=1",
                "/api/v1/materials?" + TYPED + "%0Ax=1",
                "/api/v1/materials?%7F" + TYPED + "=1",
                "/api/v1/materials?sort=level,asc&" + TYPED + "%C2%85=1",
                "/api/v1/material-level-counts?" + TYPED + "%00x=1"
            })
    void aQueryTheServerOrItsFirewallRefusesIsAMistakeOfTheRequestAndNothingTypedGetsIntoTheLog(
            String address, CapturedOutput output) throws IOException {
        String answer = ask(address);

        assertThat(answer).startsWith("HTTP/1.1 400").contains("\"code\":\"common.bad-request\"");
        assertThat(output).doesNotContain(TYPED);
    }

    @Test
    void aQueryWithMoreParametersThanTheServerReadsIsAMistakeOfTheRequest() throws IOException {
        StringBuilder query = new StringBuilder("/api/v1/materials?size=5");
        for (int number = 0; number < 1000; number++) {
            query.append("&x").append(number).append("=1");
        }

        assertThat(ask(query.toString())).startsWith("HTTP/1.1 400").contains("\"code\":\"common.bad-request\"");
    }

    // The server writes a refused address or cookie as information, the first one of a day: both levels are closed.
    @ParameterizedTest
    @ValueSource(strings = {"org.apache.coyote.http11.Http11Processor", "org.apache.tomcat.util.http.parser.Cookie"})
    void theServerWritesNoRefusedAddressAndNoRefusedCookieToTheLog(String logger, CapturedOutput output)
            throws IOException {
        assertThat(LoggerFactory.getLogger(logger).isInfoEnabled()).isFalse();

        assertThat(ask("/api/v1/materials?sort=level|" + TYPED)).startsWith("HTTP/1.1 400");
        assertThat(ask("/api/v1/materials", "; " + TYPED + " x=1; =" + TYPED)).startsWith("HTTP/1.1 200");
        assertThat(output).doesNotContain(TYPED);
    }

    @Test
    void theCommaOfTheOrderEncodedInTheAddressIsDecodedOnce() throws IOException {
        Long owner = users.idOf("anna");
        data.material(owner, "Lower", "A1", "parsed", UPLOADED);
        data.material(owner, "Higher", "C1", "parsed", UPLOADED);

        String down = ask("/api/v1/materials?sort=level%2Cdesc");

        assertThat(down).startsWith("HTTP/1.1 200");
        assertThat(down.indexOf("Higher")).isPositive().isLessThan(down.indexOf("Lower"));
        // Encoded twice, the value holds a percent sign and is no order.
        assertThat(ask("/api/v1/materials?sort=level%252Cdesc")).startsWith("HTTP/1.1 400");
    }

    // The request is written to the connection as it is: a client of Java refuses to send such an address.
    private String ask(String address) throws IOException {
        return ask(address, "");
    }

    private String ask(String address, String moreCookies) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            socket.setSoTimeout(10_000);
            String request = "GET " + address + " HTTP/1.1\r\nHost: localhost:" + port + "\r\nCookie: SESSION="
                    + session + moreCookies + "\r\nConnection: close\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
