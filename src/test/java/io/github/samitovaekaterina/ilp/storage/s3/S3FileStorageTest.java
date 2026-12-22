package io.github.samitovaekaterina.ilp.storage.s3;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.head;
import static com.github.tomakehurst.wiremock.client.WireMock.headRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import io.github.samitovaekaterina.ilp.storage.StorageConfig;
import io.github.samitovaekaterina.ilp.storage.service.FileKind;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import io.github.samitovaekaterina.ilp.storage.service.StorageException;
import io.github.samitovaekaterina.ilp.storage.service.StorageKeyException;
import io.github.samitovaekaterina.ilp.storage.service.StoredFileNotFoundException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.InputStreamResource;

// What the storage is asked and how its refusals are told; that files come back whole is checked by S3FileStorageIT.
class S3FileStorageTest {

    private static final String KEY = "materials/3f2b8c1e-5d47-4a90-8b6e-0c9d1a2b3c4d.pdf";

    private static final String ADDRESS_OF_THE_FILE = "/files/" + KEY;

    private static final String SAID_BY_THE_STORAGE = "No, says https://storage.example";

    private static final byte[] LESSON = "a lesson".getBytes(StandardCharsets.UTF_8);

    // Generous: the first request of a run is slow, and an ordinary test must not fail by the clock.
    private static final Duration LIMIT = Duration.ofSeconds(30);

    private static final Duration SHORT_LIMIT = Duration.ofMillis(300);

    private static final int LATE_ANSWER_MILLIS = 6000;

    private static final String ATTEMPTS = "aws.maxAttempts";

    // A real HTTP server on a free port of this computer: it stands in for the storage.
    @RegisterExtension
    static final WireMockExtension s3 = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private final List<S3FileStorage> opened = new ArrayList<>();

    private final S3FileStorage storage = storageWithin(LIMIT, LIMIT);

    private static String attemptsBefore;

    // The variables and the settings of AWS on a computer may ask for one attempt; this property comes before them.
    @BeforeAll
    static void allowASecondAttempt() {
        attemptsBefore = System.setProperty(ATTEMPTS, "2");
    }

    @AfterAll
    static void leaveTheAttemptsAsTheyWere() {
        if (attemptsBefore == null) {
            System.clearProperty(ATTEMPTS);
        } else {
            System.setProperty(ATTEMPTS, attemptsBefore);
        }
    }

    @AfterEach
    void closeTheStorages() {
        opened.forEach(S3FileStorage::close);
    }

    @Test
    void aFileIsSentToItsKeyInTheBucketWithASignatureMadeByTheKeysFromTheSettings() {
        s3.stubFor(put(anyUrl()).willReturn(aResponse()));

        String key = storage.put(FileKind.MATERIAL, new ByteArrayResource(LESSON));

        s3.verify(
                1,
                putRequestedFor(urlEqualTo("/files/" + key))
                        .withHeader(
                                "Authorization",
                                matching("AWS4-HMAC-SHA256 Credential=the-access-key/\\d{8}/eu-central-1/s3/.*"))
                        .withRequestBody(containing("a lesson")));
    }

    @Test
    void noChecksumIsAddedThatAnotherStorageMayNotKnow() {
        s3.stubFor(put(anyUrl()).willReturn(aResponse()));

        String key = storage.put(FileKind.MATERIAL, new ByteArrayResource(LESSON));

        s3.verify(
                1,
                putRequestedFor(urlEqualTo("/files/" + key))
                        .withoutHeader("x-amz-sdk-checksum-algorithm")
                        .withoutHeader("x-amz-checksum-crc32")
                        .withoutHeader("x-amz-trailer"));
    }

    @Test
    void aFileIsSentFromItsBeginningAgainWhenTheStorageWasBusy() {
        s3.stubFor(put(anyUrl())
                .inScenario("a busy storage")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(503))
                .willSetStateTo("free"));
        s3.stubFor(put(anyUrl())
                .inScenario("a busy storage")
                .whenScenarioStateIs("free")
                .willReturn(aResponse()));

        String key = storage.put(FileKind.MATERIAL, new ByteArrayResource(LESSON));

        s3.verify(2, putRequestedFor(urlEqualTo("/files/" + key)).withRequestBody(containing("a lesson")));
    }

    @Test
    void aStoredFileIsLeftClosed() {
        s3.stubFor(put(anyUrl()).willReturn(aResponse()));
        WatchedFile file = new WatchedFile();

        storage.put(FileKind.MATERIAL, file);

        assertThat(file.opened).isPositive();
        assertThat(file.stillOpen).isEmpty();
    }

    @Test
    void aFileThatCannotBeReadIsAFailureAndIsNotSent() {
        ByteArrayResource unreadable = new ByteArrayResource(LESSON) {
            @Override
            public InputStream getInputStream() throws IOException {
                throw new IOException("The file is gone");
            }
        };

        assertThatThrownBy(() -> storage.put(FileKind.MATERIAL, unreadable))
                .isInstanceOf(StorageException.class)
                .hasRootCauseMessage("The file is gone");
        assertThat(s3.getAllServeEvents()).isEmpty();
    }

    @Test
    void aContentThatIsReadOnlyOnceIsRefusedAndIsNotSent() {
        InputStreamResource once = new InputStreamResource(new ByteArrayInputStream(LESSON));

        assertThatThrownBy(() -> storage.put(FileKind.MATERIAL, once)).isInstanceOf(IllegalArgumentException.class);
        assertThat(s3.getAllServeEvents()).isEmpty();
    }

    @Test
    void aRefusalToStoreNamesTheFileAndTheCodeOfTheAnswer() {
        s3.stubFor(put(anyUrl()).willReturn(refusal(403, "AccessDenied")));

        assertThatThrownBy(() -> storage.put(FileKind.MATERIAL, new ByteArrayResource(LESSON)))
                .isExactlyInstanceOf(StorageException.class)
                .hasMessageMatching("The file materials/\\S+\\.pdf could not be stored: the storage answered 403");
    }

    @Test
    void aFileWhoseAnswerWasLostIsNamedBecauseTheStorageMayHaveKeptIt() {
        s3.stubFor(put(anyUrl()).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        assertThatThrownBy(() -> storage.put(FileKind.MATERIAL, new ByteArrayResource(LESSON)))
                .isExactlyInstanceOf(StorageException.class)
                .hasMessageStartingWith("The file materials/")
                .hasMessageContaining(".pdf could not be stored: the storage did not answer, ");
    }

    @Test
    void aStoredFileIsReadFromItsKeyInTheBucket() throws IOException {
        s3.stubFor(get(urlEqualTo(ADDRESS_OF_THE_FILE)).willReturn(aResponse().withBody(LESSON)));

        try (InputStream bytes = storage.open(KEY)) {
            assertThat(bytes.readAllBytes()).isEqualTo(LESSON);
        }
    }

    @Test
    void aFileTheStorageDoesNotHaveIsNotFound() {
        s3.stubFor(get(anyUrl()).willReturn(refusal(404, "NoSuchKey")));

        assertThatThrownBy(() -> storage.open(KEY))
                .isInstanceOf(StoredFileNotFoundException.class)
                .hasMessageContaining(KEY);
    }

    @Test
    void aMissingBucketIsNotTakenForAMissingFile() {
        s3.stubFor(get(anyUrl()).willReturn(refusal(404, "NoSuchBucket")));

        assertThatThrownBy(() -> storage.open(KEY))
                .isExactlyInstanceOf(StorageException.class)
                .hasMessage("The stored file " + KEY + " could not be opened: the storage answered 404");
    }

    @Test
    void aFileIsDeletedByItsKeyInTheBucket() {
        s3.stubFor(delete(anyUrl()).willReturn(aResponse().withStatus(204)));

        storage.delete(KEY);

        s3.verify(1, deleteRequestedFor(urlEqualTo(ADDRESS_OF_THE_FILE)));
    }

    @Test
    void aRefusalToDeleteNamesTheFileAndTheCodeOfTheAnswer() {
        s3.stubFor(delete(anyUrl()).willReturn(refusal(403, "AccessDenied")));

        assertThatThrownBy(() -> storage.delete(KEY))
                .isExactlyInstanceOf(StorageException.class)
                .hasMessage("The stored file " + KEY + " could not be deleted: the storage answered 403");
    }

    @Test
    void deletingAFileThatTheStorageSaysItDoesNotHaveIsNotAMistake() {
        s3.stubFor(delete(anyUrl()).willReturn(refusal(404, "NoSuchKey")));

        assertThatCode(() -> storage.delete(KEY)).doesNotThrowAnyException();
    }

    @Test
    void aMissingBucketIsNotTakenForADeletedFile() {
        s3.stubFor(delete(anyUrl()).willReturn(refusal(404, "NoSuchBucket")));

        assertThatThrownBy(() -> storage.delete(KEY))
                .isExactlyInstanceOf(StorageException.class)
                .hasMessage("The stored file " + KEY + " could not be deleted: the storage answered 404");
    }

    @Test
    void anAnswer404WithoutAReasonIsNotTakenForADeletedFile() {
        s3.stubFor(delete(anyUrl()).willReturn(aResponse().withStatus(404)));

        assertThatThrownBy(() -> storage.delete(KEY))
                .isExactlyInstanceOf(StorageException.class)
                .hasMessage("The stored file " + KEY + " could not be deleted: the storage answered 404");
    }

    // The log prints a failure with every cause, so none of them may repeat what the storage or the library said.
    @ParameterizedTest
    @ValueSource(strings = {"AccessDenied", "NoSuchKey"})
    void aFailureRepeatsNothingOfWhatTheStorageSaid(String code) {
        s3.stubFor(any(anyUrl()).willReturn(refusal("NoSuchKey".equals(code) ? 404 : 403, code)));

        assertThatThrownBy(() -> storage.open(KEY))
                .isInstanceOf(StorageException.class)
                .satisfies(failure -> assertThat(everythingTheLogWouldGetOf(failure))
                        .contains(KEY)
                        .doesNotContain(SAID_BY_THE_STORAGE));
    }

    @Test
    void whenTheApplicationStopsTheConnectionsToTheStorageAreClosed() {
        s3.stubFor(head(anyUrl()).willReturn(aResponse()));
        AtomicReference<FileStorage> used = new AtomicReference<>();

        new ApplicationContextRunner()
                .withUserConfiguration(StorageConfig.class)
                .withPropertyValues(
                        "ilp.storage.kind=s3",
                        "ilp.storage.s3.endpoint=" + s3.getRuntimeInfo().getHttpBaseUrl(),
                        "ilp.storage.s3.region=eu-central-1",
                        "ilp.storage.s3.bucket=files",
                        "ilp.storage.s3.access-key=the-access-key",
                        "ilp.storage.s3.secret-key=the-secret-key",
                        "ilp.storage.s3.call-timeout=30s",
                        "ilp.storage.s3.check-timeout=30s")
                .run(context -> {
                    used.set(context.getBean(FileStorage.class));
                    used.get().checkAccess();
                });

        assertThatThrownBy(() -> used.get().checkAccess()).isInstanceOf(RuntimeException.class);
        s3.verify(1, headRequestedFor(anyUrl()));
    }

    @Test
    void theStorageIsNotAskedForAKeyThatTheServerDidNotMake() {
        assertThatThrownBy(() -> storage.open("../" + KEY)).isInstanceOf(StorageKeyException.class);
        assertThatThrownBy(() -> storage.delete("../" + KEY)).isInstanceOf(StorageKeyException.class);

        assertThat(s3.getAllServeEvents()).isEmpty();
    }

    @Test
    void theCheckOfAccessAsksForTheBucket() {
        s3.stubFor(head(anyUrl()).willReturn(aResponse()));

        storage.checkAccess();

        s3.verify(1, headRequestedFor(urlPathMatching("/files/?")));
    }

    @Test
    void aRefusalOfTheBucketIsNamedByTheCodeOfTheAnswer() {
        s3.stubFor(head(anyUrl()).willReturn(aResponse().withStatus(403)));

        assertThatThrownBy(storage::checkAccess)
                .isExactlyInstanceOf(StorageException.class)
                .hasMessage("The bucket of the file storage cannot be reached: the storage answered 403");
    }

    @Test
    void aBrokenConnectionIsToldWithoutTheAddressOfTheStorage() {
        s3.stubFor(head(anyUrl()).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        assertThatThrownBy(storage::checkAccess)
                .isExactlyInstanceOf(StorageException.class)
                .hasMessageStartingWith("The bucket of the file storage cannot be reached: ")
                .hasMessageContaining("the storage did not answer, ")
                .hasMessageEndingWith("Exception")
                .hasNoCause();
    }

    @Test
    void theCheckOfAccessDoesNotWaitLongerThanItsOwnLimit() {
        s3.stubFor(head(anyUrl()).willReturn(aResponse().withFixedDelay(LATE_ANSWER_MILLIS)));
        S3FileStorage impatient = storageWithin(LIMIT, SHORT_LIMIT);

        assertGivesUpEarly(impatient::checkAccess);
    }

    @Test
    void anOperationDoesNotWaitLongerThanItsLimit() {
        s3.stubFor(delete(anyUrl()).willReturn(aResponse().withStatus(204).withFixedDelay(LATE_ANSWER_MILLIS)));
        S3FileStorage impatient = storageWithin(SHORT_LIMIT, LIMIT);

        assertGivesUpEarly(() -> impatient.delete(KEY));
    }

    private static void assertGivesUpEarly(Runnable operation) {
        Instant start = Instant.now();

        assertThatThrownBy(operation::run)
                .isExactlyInstanceOf(StorageException.class)
                .hasMessageContaining("the storage did not answer");
        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofMillis(LATE_ANSWER_MILLIS));
    }

    private static ResponseDefinitionBuilder refusal(int status, String name) {
        return aResponse()
                .withStatus(status)
                .withHeader("Content-Type", "application/xml")
                .withBody("<Error><Code>" + name + "</Code><Message>" + SAID_BY_THE_STORAGE + "</Message></Error>");
    }

    private S3FileStorage storageWithin(Duration callTimeout, Duration checkTimeout) {
        S3FileStorage storage = new S3FileStorage(new S3Settings(
                s3.getRuntimeInfo().getHttpBaseUrl(),
                "eu-central-1",
                "files",
                "the-access-key",
                "the-secret-key",
                callTimeout,
                checkTimeout));
        opened.add(storage);
        return storage;
    }

    private static String everythingTheLogWouldGetOf(Throwable failure) {
        StringWriter text = new StringWriter();
        failure.printStackTrace(new PrintWriter(text));
        return text.toString();
    }

    /** A file that knows which of its streams nobody has closed. */
    private static final class WatchedFile extends ByteArrayResource {

        private final Set<InputStream> stillOpen = new HashSet<>();

        private int opened;

        private WatchedFile() {
            super(LESSON);
        }

        @Override
        public InputStream getInputStream() {
            opened++;
            InputStream stream = new ByteArrayInputStream(LESSON) {
                @Override
                public void close() {
                    stillOpen.remove(this);
                }
            };
            stillOpen.add(stream);
            return stream;
        }
    }
}
