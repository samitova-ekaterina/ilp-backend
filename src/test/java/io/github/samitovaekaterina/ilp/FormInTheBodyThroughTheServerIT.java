package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.servlet.MockMvc;

/** A form in the body of PUT, PATCH or DELETE is not read, so a broken one breaks nothing. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class FormInTheBodyThroughTheServerIT extends IntegrationTestBase {

    // A word that no line of the log holds by itself.
    private static final String TYPED = "Quillfeather";

    // What the server writes when an exception leaves the application: the line of an answer 500.
    private static final String LEFT_THE_APPLICATION = "Servlet.service()";

    @Autowired
    private MockMvc mockMvc;

    @LocalServerPort
    private int port;

    private TestUsers users;

    @BeforeEach
    void prepareTheUsers() {
        users = new TestUsers(mockMvc, "form-in-the-body.test");
    }

    @AfterEach
    void removeTheUsers() {
        users.removeAll();
    }

    // A percent sign that begins no encoded character, in the middle of the form and at its end.
    @ParameterizedTest
    @CsvSource({
        "PUT, /api/v1/users/me/teaching, Quillfeather=%QuQuillfeather",
        "PATCH, /api/v1/users/me, Quillfeather=%QuQuillfeather",
        "DELETE, /api/v1/sessions/current, Quillfeather=Quillfeather%",
        "PATCH, /api/v1/no-such-address, %"
    })
    void aBrokenFormOfAVisitorIsRefusedForTheMissingTokenAndNoExceptionLeavesTheApplication(
            String method, String address, String form, CapturedOutput output) throws IOException {
        String answer = ask(method, address, form, "");

        assertThat(answer).startsWith("HTTP/1.1 403").contains("\"code\":\"auth.csrf\"");
        assertThat(output).doesNotContain(TYPED).doesNotContain(LEFT_THE_APPLICATION);
    }

    @Test
    void aBrokenFormWithTheSessionAndTheTokenIsAnsweredByTheAddressAsABodyOfTheWrongType(CapturedOutput output)
            throws Exception {
        String session = users.learner("anna").getValue();
        String signedIn = "Cookie: SESSION=" + session + "; " + AntiForgery.COOKIE + "=token-of-this-test\r\n"
                + AntiForgery.HEADER + ": token-of-this-test\r\n";

        String answer = ask("PATCH", "/api/v1/users/me", TYPED + "=%Qu" + TYPED, signedIn);

        assertThat(answer).startsWith("HTTP/1.1 415").contains("\"code\":\"common.unsupported-media-type\"");
        assertThat(output).doesNotContain(TYPED).doesNotContain(LEFT_THE_APPLICATION);
    }

    // The request is written to the connection as it is, with the length of its form.
    private String ask(String method, String address, String form, String headers) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            socket.setSoTimeout(10_000);
            String request = method + " " + address + " HTTP/1.1\r\nHost: localhost:" + port + "\r\n" + headers
                    + "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: " + form.length()
                    + "\r\nConnection: close\r\n\r\n" + form;
            socket.getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
