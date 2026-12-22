package io.github.samitovaekaterina.ilp.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;

/** What every file storage must do: the tests of each implementation extend this class and pass the same set. */
public abstract class FileStorageContract {

    private static final String UUID_OF_NO_FILE = "3f2b8c1e-5d47-4a90-8b6e-0c9d1a2b3c4d";

    // More than the buffers on the way hold: the beginning of a cut file has left before the failure.
    private static final int BEGINNING = 100_000;

    private final List<String> stored = new ArrayList<>();

    protected abstract FileStorage storage();

    // One of the storages is a real one, outside this computer: a test leaves no files there.
    @AfterEach
    void deleteWhatWasStored() {
        // One deletion that fails does not keep the others from being tried.
        assertAll(stored.stream().map(key -> () -> storage().delete(key)));
    }

    @Test
    void aStoredFileIsReadBackByteForByte() throws IOException {
        byte[] content = everyByteManyTimes();

        String key = store(file(content));

        assertThat(read(key)).isEqualTo(content);
    }

    @Test
    void anEmptyFileIsStoredToo() throws IOException {
        String key = store(file(new byte[0]));

        assertThat(read(key)).isEmpty();
    }

    @Test
    void theKeyIsMadeByTheServerAndHoldsNothingOfTheNameOfTheFile() {
        Resource named = new ByteArrayResource(text("a lesson")) {
            @Override
            public String getFilename() {
                return "../lesson.pdf";
            }
        };

        String key = store(named);

        assertThat(key).matches("materials/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.pdf");
    }

    @Test
    void everyFileKeepsAKeyAndAContentOfItsOwn() throws IOException {
        String first = store(file(text("the first")));
        String second = store(file(text("the second")));

        assertThat(read(first)).isEqualTo(text("the first"));
        assertThat(read(second)).isEqualTo(text("the second"));
    }

    @Test
    void aDeletedFileIsNotFoundAndTheOthersStay() throws IOException {
        String deleted = store(file(text("the first")));
        String kept = store(file(text("the second")));

        storage().delete(deleted);

        assertThatThrownBy(() -> read(deleted)).isInstanceOf(StoredFileNotFoundException.class);
        assertThat(read(kept)).isEqualTo(text("the second"));
    }

    @Test
    void readingAFileThatWasNeverStoredSaysThatItIsNotThere() {
        String key = "materials/" + UUID_OF_NO_FILE + ".pdf";

        assertThatThrownBy(() -> read(key))
                .isInstanceOf(StoredFileNotFoundException.class)
                .hasMessageContaining(key);
    }

    @Test
    void deletingAFileThatIsNotThereIsNotAMistake() {
        FileStorage storage = storage();
        String deleted = store(file(text("a lesson")));
        String neverStored = FileKind.MATERIAL.newKey();
        storage.delete(deleted);

        assertThatCode(() -> storage.delete(deleted)).doesNotThrowAnyException();
        assertThatCode(() -> storage.delete(neverStored)).doesNotThrowAnyException();
    }

    // The upload of a file gives such a resource, and Spring says of it that it is already open.
    @Test
    void theFileOfAnUploadIsStored() throws IOException {
        Resource uploaded = new MockMultipartFile("file", text("a lesson")).getResource();

        String key = store(uploaded);

        assertThat(read(key)).isEqualTo(text("a lesson"));
    }

    @Test
    void aContentThatIsReadOnlyOnceIsRefusedBeforeItIsRead() throws IOException {
        InputStream once = new ByteArrayInputStream(text("a lesson"));

        assertThatThrownBy(() -> store(new InputStreamResource(once))).isInstanceOf(IllegalArgumentException.class);
        assertThat(once.readAllBytes()).isEqualTo(text("a lesson"));
    }

    @ParameterizedTest
    @MethodSource("failuresOfReading")
    void aFileThatCannotBeReadToItsEndIsAFailureThatNamesItsKey(Exception failure) {
        assertThatThrownBy(() -> store(cutInTheMiddle(failure)))
                .isExactlyInstanceOf(StorageException.class)
                .hasMessageMatching("The file materials/\\S+\\.pdf could not be .*");
    }

    protected static Stream<Exception> failuresOfReading() {
        IOException cut = new IOException("The connection was cut");
        return Stream.of(cut, new UncheckedIOException(cut));
    }

    // Each key breaks the form in one place; the same key without the fault is read in the test of a missing file.
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "../materials/" + UUID_OF_NO_FILE + ".pdf",
                "materials/../" + UUID_OF_NO_FILE + ".pdf",
                "materials/..\\" + UUID_OF_NO_FILE + ".pdf",
                "/materials/" + UUID_OF_NO_FILE + ".pdf",
                "C:\\materials/" + UUID_OF_NO_FILE + ".pdf",
                "other/" + UUID_OF_NO_FILE + ".pdf",
                UUID_OF_NO_FILE + ".pdf",
                "materials/lesson.pdf",
                "materials/3F2B8C1E-5D47-4A90-8B6E-0C9D1A2B3C4D.pdf",
                "materials/" + UUID_OF_NO_FILE + ".exe",
                "materials/" + UUID_OF_NO_FILE + "xpdf",
                "materials/" + UUID_OF_NO_FILE + ".pdf/..",
                "materials/" + UUID_OF_NO_FILE + ".pdf\n",
                "materials/" + UUID_OF_NO_FILE + ".pdf\0"
            })
    void aKeyThatTheServerDidNotMakeIsRefused(String foreign) {
        FileStorage storage = storage();

        assertThatThrownBy(() -> storage.open(foreign)).isInstanceOf(StorageKeyException.class);
        assertThatThrownBy(() -> storage.delete(foreign)).isInstanceOf(StorageKeyException.class);
    }

    @Test
    void aStorageThatWorksPassesTheCheckOfAccess() {
        FileStorage storage = storage();

        assertThatCode(storage::checkAccess).doesNotThrowAnyException();
    }

    protected String store(Resource content) {
        String key = storage().put(FileKind.MATERIAL, content);
        stored.add(key);
        return key;
    }

    protected static Resource file(byte[] content) {
        return new ByteArrayResource(content);
    }

    /** Gives the beginning of a file and then fails, as a lost connection does. */
    protected static Resource cutInTheMiddle(Exception failure) {
        return new AbstractResource() {
            @Override
            public String getDescription() {
                return "a file cut in the middle";
            }

            @Override
            public long contentLength() {
                return 2 * BEGINNING;
            }

            @Override
            public InputStream getInputStream() {
                InputStream cut = new InputStream() {
                    @Override
                    public int read() throws IOException {
                        if (failure instanceof IOException checked) {
                            throw checked;
                        }
                        throw (RuntimeException) failure;
                    }
                };
                return new SequenceInputStream(new ByteArrayInputStream(new byte[BEGINNING]), cut);
            }
        };
    }

    protected static byte[] text(String content) {
        return content.getBytes(StandardCharsets.UTF_8);
    }

    protected byte[] read(String key) throws IOException {
        try (InputStream bytes = storage().open(key)) {
            return bytes.readAllBytes();
        }
    }

    // Larger than the buffers on the way, and with every value a byte can have: a change of any of them is seen.
    private static byte[] everyByteManyTimes() {
        byte[] content = new byte[300_007];
        for (int i = 0; i < content.length; i++) {
            content[i] = (byte) (i * 31 + i / 256);
        }
        return content;
    }
}
