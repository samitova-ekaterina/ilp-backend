package io.github.samitovaekaterina.ilp.materials.web;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.AntiForgery;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.StoredTestFiles;
import io.github.samitovaekaterina.ilp.storage.StorageSettings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

// MockMvc reads no form from the network, so the limits of the server work only here.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "ilp.materials.upload.max-file-size=100KB")
@ExtendWith(OutputCaptureExtension.class)
class UploadThroughTheServerIT extends IntegrationTestBase {

    private static final int LARGEST = 100 * 1024;

    private static final String BOUNDARY = "the-boundary-of-this-test";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StorageSettings storage;

    @LocalServerPort
    private int port;

    @TempDir
    private Path folder;

    private TestUsers users;

    private String session;

    private List<Path> filesBefore;

    @BeforeEach
    void aLearnerIsSignedIn() throws Exception {
        users = new TestUsers(mockMvc, "upload-through-the-server.test");
        session = users.learner("anna").getValue();
        filesBefore = stored().all();
    }

    @AfterEach
    void removeTheUsersWithTheirMaterialsAndFiles() throws IOException {
        List<String> files = asOwner()
                .queryForList(
                        "SELECT file_location FROM core.material WHERE owner_user_id = ?",
                        String.class,
                        users.idOf("anna"));
        users.removeAll();
        stored().deleteByKeys(files);
    }

    @Test
    void aFileOfExactlyTheLargestSizeIsTaken() throws Exception {
        HttpResponse<String> answer = send(form("Unit 5.pdf", lessonOf(LARGEST)));

        assertThat(answer.statusCode()).isEqualTo(201);
        assertThat(JSON.readTree(answer.body()).path("sizeBytes").asInt()).isEqualTo(LARGEST);
    }

    @Test
    void aFileLargerByOneByteIsRefusedAndNothingIsKept(CapturedOutput output) throws Exception {
        HttpResponse<String> answer = send(form("Unit 5.pdf", lessonOf(LARGEST + 1)));

        assertRefusedAsTooLarge(answer);
        assertWrittenToTheLog("material.file-too-large", output);
    }

    @Test
    void aRequestOverTheLimitOfTheWholeFormIsRefusedTheSameWay(CapturedOutput output) throws Exception {
        HttpResponse<String> answer = send(form("Unit 5.pdf", new byte[LARGEST + 1024 * 1024 + 1]));

        assertRefusedAsTooLarge(answer);
        assertWrittenToTheLog("material.file-too-large", output);
    }

    // Each field and the file are within the limit of one part: only all of them together are too much.
    @ParameterizedTest
    @CsvSource({"11, 413", "10, 201"})
    void theFieldsAndTheFileAreCountedTogether(int fields, int status) throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (int number = 0; number < fields; number++) {
            body.write(field("more" + number, "x".repeat(LARGEST - 100)));
        }
        body.write(form("Unit 5.pdf", lessonOf(LARGEST)));

        HttpResponse<String> answer = send(body.toByteArray());

        assertThat(answer.statusCode()).isEqualTo(status);
        if (status == 413) {
            assertRefusedAsTooLarge(answer);
        }
    }

    @Test
    void aFileOverTheLimitWithoutTheAntiForgeryTokenIsRefusedForTheToken() throws Exception {
        HttpResponse<String> answer = send(form("Unit 5.pdf", lessonOf(LARGEST + 1)), false);

        assertThat(answer.statusCode()).isEqualTo(403);
        assertThat(JSON.readTree(answer.body()).path("code").asText()).isEqualTo("auth.csrf");
        assertNothingIsKept();
    }

    @Test
    void theLongestNameAComputerAllowsIsTaken() throws Exception {
        // 255 characters, each of two bytes on its way: more than the server takes in a header of a part by default.
        HttpResponse<String> answer = send(form("Щ".repeat(251) + ".pdf", lessonOf(2000)));

        assertThat(answer.statusCode()).isEqualTo(201);
        assertThat(JSON.readTree(answer.body()).path("name").asText()).isEqualTo("Щ".repeat(100));
    }

    @Test
    void aFormThatIsCutOffIsAnsweredAsAMistakeOfTheRequest(CapturedOutput output) throws Exception {
        byte[] whole = form("Unit 5.pdf", lessonOf(2000));

        HttpResponse<String> answer = send(Arrays.copyOf(whole, whole.length / 2));

        assertThat(answer.statusCode()).isEqualTo(400);
        assertThat(JSON.readTree(answer.body()).path("code").asText()).isEqualTo("common.bad-request");
        assertNothingIsKept();
        assertWrittenToTheLog("common.bad-request", output);
    }

    // The level is unknown both times: with a file over the limit the server does not come to the fields.
    @Test
    void theSizeOfTheFileIsCheckedBeforeTheFieldsOfTheForm() throws Exception {
        HttpResponse<String> within = send(form("Unit 5.pdf", "B7", lessonOf(LARGEST)));
        HttpResponse<String> over = send(form("Unit 5.pdf", "B7", lessonOf(LARGEST + 1)));

        assertThat(within.statusCode()).isEqualTo(400);
        assertThat(JSON.readTree(within.body()).path("errors"))
                .isEqualTo(JSON.readTree("[{\"field\": \"level\", \"code\": \"unknown\"}]"));
        assertRefusedAsTooLarge(over);
        assertThat(JSON.readTree(over.body()).has("errors")).isFalse();
    }

    @Test
    void aFileSentAsATextIsAnsweredAsAFieldOfAnotherKind() throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(field("file", "just a text"));
        body.write(("--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpResponse<String> answer = send(body.toByteArray());

        assertThat(answer.statusCode()).isEqualTo(400);
        assertThat(JSON.readTree(answer.body()).path("errors"))
                .isEqualTo(JSON.readTree("[{\"field\": \"file\", \"code\": \"type-mismatch\"}]"));
        assertNothingIsKept();
    }

    @Test
    void aBrowserThatSentNoFileIsToldThatTheFileIsEmpty() throws Exception {
        JsonNode problem = JSON.readTree(send(form("", new byte[0])).body());

        assertThat(problem.path("errors").path(0).path("field").asText()).isEqualTo("file");
        assertThat(problem.path("errors").path(0).path("code").asText()).isEqualTo("empty");
    }

    private void assertRefusedAsTooLarge(HttpResponse<String> answer) throws IOException {
        assertThat(answer.statusCode()).isEqualTo(413);
        assertThat(answer.headers().firstValue("Content-Type")).contains("application/problem+json");
        assertThat(JSON.readTree(answer.body()).path("code").asText()).isEqualTo("material.file-too-large");
        assertNothingIsKept();
    }

    private void assertNothingIsKept() throws IOException {
        assertThat(materialsOfAnna()).isZero();
        assertThat(stored().all()).isEqualTo(filesBefore);
    }

    // The line is written after the answer has gone, so the test may come first; the wait has an end.
    private void assertWrittenToTheLog(String reason, CapturedOutput output) {
        String line = "material-upload refused: " + reason + ", user " + users.idOf("anna");
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(output).contains(line).doesNotContain("Unit 5"));
    }

    private Integer materialsOfAnna() {
        return asOwner()
                .queryForObject(
                        "SELECT count(*) FROM core.material WHERE owner_user_id = ?",
                        Integer.class,
                        users.idOf("anna"));
    }

    // A PDF may have anything after its end, so the size of a file is chosen to a byte.
    private byte[] lessonOf(int size) throws IOException {
        byte[] lesson = Files.readAllBytes(pdf(folder, text("Lesson")));
        byte[] filled = Arrays.copyOf(lesson, size);
        Arrays.fill(filled, lesson.length, size, (byte) '\n');
        return filled;
    }

    private static byte[] form(String fileName, byte[] content) throws IOException {
        return form(fileName, "B1", content);
    }

    private static byte[] form(String fileName, String level, byte[] content) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(field("level", level));
        body.write(field("studyLanguage", "en"));
        body.write(field("rightsConfirmed", "true"));
        body.write(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + fileName
                        + "\"\r\nContent-Type: application/pdf\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        body.write(content);
        body.write(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return body.toByteArray();
    }

    private static byte[] field(String name, String value) {
        return ("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n")
                .getBytes(StandardCharsets.UTF_8);
    }

    private HttpResponse<String> send(byte[] body) throws Exception {
        return send(body, true);
    }

    private HttpResponse<String> send(byte[] body, boolean withTheToken) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpRequest.Builder request = HttpRequest.newBuilder(
                            URI.create("http://localhost:" + port + "/api/v1/materials"))
                    .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                    .header("Cookie", "SESSION=" + session + "; " + AntiForgery.COOKIE + "=token")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body));
            if (withTheToken) {
                request.header(AntiForgery.HEADER, "token");
            }
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private StoredTestFiles stored() {
        return new StoredTestFiles(storage.disk().folder());
    }
}
