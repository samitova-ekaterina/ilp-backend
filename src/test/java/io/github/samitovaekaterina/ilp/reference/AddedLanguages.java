package io.github.samitovaekaterina.ilp.reference;

import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The languages a test needs beside the ones of the migrations. A language of materials is one with recognition words.
 * Everything is added as the owner of the tables, and only what was added is removed after the test.
 */
public final class AddedLanguages {

    private final JdbcTemplate owner;

    private final List<Runnable> removals = new ArrayList<>();

    public AddedLanguages(JdbcTemplate owner) {
        this.owner = owner;
    }

    public void add(String code, String name) {
        Long id = owner.queryForObject(
                "INSERT INTO core.language (code, name) VALUES (?, ?) RETURNING id", Long.class, code, name);
        removals.addFirst(() -> owner.update("DELETE FROM core.language WHERE id = ?", id));
    }

    /** Gives a language its recognition words: from now on materials may be in it. */
    public void openForMaterials(String code) {
        List<Long> words = owner.queryForList(
                "INSERT INTO core.recognition_word (language_id, purpose, phrase)"
                        + " SELECT l.id, 'exercise_start', w.phrase FROM core.language l"
                        + " CROSS JOIN (VALUES ('one'), ('two')) AS w (phrase) WHERE l.code = ? RETURNING id",
                Long.class,
                code);
        if (words.isEmpty()) {
            throw new IllegalArgumentException("There is no language with the code " + code);
        }
        removals.addFirst(
                () -> words.forEach(id -> owner.update("DELETE FROM core.recognition_word WHERE id = ?", id)));
    }

    /** The users of the test are removed before: their materials and courses hold the languages. */
    public void removeAll() {
        removals.forEach(Runnable::run);
        removals.clear();
    }
}
