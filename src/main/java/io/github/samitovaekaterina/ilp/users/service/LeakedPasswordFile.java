package io.github.samitovaekaterina.ilp.users.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** The frequent leaked passwords kept in the project as SHA-256 hashes: no password lies in the repository. */
@Component
public class LeakedPasswordFile {

    static final String RESOURCE = "passwords/leaked-passwords-sha256.txt";

    private final Set<String> hashes = read();

    public boolean contains(String password) {
        return hashes.contains(Sha256.hex(password));
    }

    // Read once, when the application starts: the file is small and never changes while the application runs.
    private static Set<String> read() {
        try (InputStream file = new ClassPathResource(RESOURCE).getInputStream()) {
            return new String(file.readAllBytes(), StandardCharsets.US_ASCII)
                    .lines()
                    .collect(Collectors.toUnmodifiableSet());
        } catch (IOException e) {
            throw new UncheckedIOException("The list of leaked passwords cannot be read", e);
        }
    }
}
