package io.github.samitovaekaterina.ilp.storage.service;

import java.util.Arrays;
import java.util.UUID;
import java.util.regex.Pattern;

/** The kinds of files the application stores; each has its own place and its own form of a key. */
public enum FileKind {
    MATERIAL("materials/", ".pdf");

    // The form UUID.toString() gives: the check accepts nothing that the server did not make itself.
    private static final String UUID_FORM = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}";

    private final String prefix;

    private final String extension;

    private final Pattern form;

    FileKind(String prefix, String extension) {
        this.prefix = prefix;
        this.extension = extension;
        this.form = Pattern.compile(Pattern.quote(prefix) + UUID_FORM + Pattern.quote(extension));
    }

    public String newKey() {
        return prefix + UUID.randomUUID() + extension;
    }

    /**
     * Checks that the key has the form of a key made by the server. Refuses any other key, such as a path that leads
     * out of the storage, with {@link StorageKeyException}.
     */
    public static void requireKey(String key) {
        if (key == null
                || Arrays.stream(values())
                        .noneMatch(kind -> kind.form.matcher(key).matches())) {
            throw new StorageKeyException();
        }
    }
}
