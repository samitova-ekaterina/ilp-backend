package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class FailedAttemptTableIT extends IntegrationTestBase {

    private static final String HASH = "5ffed2e1bd56b37e3a974a269a1c26a9af87f6854ca60448473a729256ee040f";

    private static final String ADD_ROW = """
            INSERT INTO core.failed_attempt (attempt_kind, subject_hash, failures, last_failure_at)
            VALUES (?, ?, ?, now())
            """;

    @AfterEach
    void removeTheRows() {
        asOwner().update("DELETE FROM core.failed_attempt");
    }

    @Test
    void anUnknownKindOfAttemptIsRejected() {
        assertThatThrownBy(() -> addRow("password_reset", HASH, 1))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_failed_attempt__attempt_kind");
    }

    @Test
    void requestsForALetterAndWrongCurrentPasswordsAreCountedToo() {
        addRow("letter_request", HASH, 1);
        addRow("password_check", HASH, 1);

        Integer rows = asOwner().queryForObject("SELECT count(*) FROM core.failed_attempt", Integer.class);
        assertThat(rows).isEqualTo(2);
    }

    @Test
    void anAddressItselfCannotBeStoredInPlaceOfItsHash() {
        assertThatThrownBy(() -> addRow("sign_in", "anna@example.com", 1))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_failed_attempt__subject_hash_format");
    }

    @Test
    void aRowWithoutAFailureIsRejected() {
        assertThatThrownBy(() -> addRow("sign_in", HASH, 0))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_failed_attempt__failures_positive");
    }

    @Test
    void oneAddressHasOneRowForAKindOfAttemptAndARowOfItsOwnForTheOtherKind() {
        addRow("sign_in", HASH, 1);
        addRow("registration", HASH, 1);

        assertThatThrownBy(() -> addRow("sign_in", HASH, 2))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_failed_attempt__kind_subject");
    }

    @Test
    void theApplicationReadsAddsChangesAndRemovesRowsAndTheReadingRoleSeesNone() {
        assertThat(mayDo("ilp_write", "SELECT")).isTrue();
        assertThat(mayDo("ilp_write", "INSERT")).isTrue();
        assertThat(mayDo("ilp_write", "UPDATE")).isTrue();
        assertThat(mayDo("ilp_write", "DELETE")).isTrue();
        assertThat(mayDo("ilp_read", "SELECT")).isFalse();
    }

    private static void addRow(String kind, String subjectHash, int failures) {
        asOwner().update(ADD_ROW, kind, subjectHash, failures);
    }

    private static Boolean mayDo(String role, String action) {
        return asOwner()
                .queryForObject("SELECT has_table_privilege(?, 'core.failed_attempt', ?)", Boolean.class, role, action);
    }
}
