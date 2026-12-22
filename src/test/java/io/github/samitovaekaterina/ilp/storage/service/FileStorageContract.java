package io.github.samitovaekaterina.ilp.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;

/** What every file storage must do: the tests of each implementation extend this class and pass the same set. */
public abstract class FileStorageContract {

    private static final String UUID_OF_NO_FILE = "3f2b8c1e-5d47-4a90-8b6e-0c9d1a2b3c4d";

    private final List<String> stored = new ArrayList<>();

    protected abstract FileStorage storage();

    // One of the storages is a real one, outside this computer: a test leaves no files there.
    @AfterEach
    void deleteWhatWasStored() {
        stored.forEach(storage()::delete);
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
