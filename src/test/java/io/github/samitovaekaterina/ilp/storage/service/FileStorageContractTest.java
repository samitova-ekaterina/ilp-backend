package io.github.samitovaekaterina.ilp.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;

// The common set cleans up after itself, in a real storage too, so its cleaning is tested as well.
class FileStorageContractTest {

    @Test
    void whenTheFirstFileCannotBeDeletedTheSecondIsStillDeletedAndTheTestFails() {
        StorageThatKeepsTheFirstFile storage = new StorageThatKeepsTheFirstFile();
        FileStorageContract set = new FileStorageContract() {
            @Override
            protected FileStorage storage() {
                return storage;
            }
        };
        String first = set.store(FileStorageContract.file(new byte[0]));
        String second = set.store(FileStorageContract.file(new byte[0]));

        assertThatThrownBy(set::deleteWhatWasStored).hasMessageContaining(first);
        assertThat(storage.asked).containsExactly(first, second);
    }

    private static final class StorageThatKeepsTheFirstFile implements FileStorage {

        private final List<String> asked = new ArrayList<>();

        @Override
        public String put(FileKind kind, Resource content) {
            return kind.newKey();
        }

        @Override
        public void delete(String key) {
            asked.add(key);
            if (asked.size() == 1) {
                throw new StorageException("The stored file " + key + " could not be deleted");
            }
        }

        @Override
        public InputStream open(String key) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void checkAccess() {
            throw new UnsupportedOperationException();
        }
    }
}
