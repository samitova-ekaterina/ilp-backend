package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import javax.sql.DataSource;
import liquibase.exception.LiquibaseException;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@Tag("integration")
class GroupTablesIT {

    private static final String FORM_OF_A_PUBLIC_CODE = "[2-9A-HJKMNP-Z]{10}";

    private static final String THE_FIRST_GROUP = "(SELECT min(id) FROM core.study_group)";

    private static final String THE_FIRST_LINK = "(SELECT min(id) FROM core.learning_link)";

    private static final String THE_LAST_LINK = "(SELECT max(id) FROM core.learning_link)";

    private static JdbcTemplate owner;

    @BeforeAll
    static void buildADatabaseWithTheTestData() throws LiquibaseException {
        // Its own database: the one the other tests share has no test data, and the migration under test fills the
        // rows that existed before it.
        DataSource database = TestDatabase.start().ownerDataSource();
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(database);
        liquibase.setChangeLog("classpath:db/changelog/db.changelog-master.yaml");
        // No context is named, so the change sets with test data are applied too.
        liquibase.setContexts("");
        liquibase.setResourceLoader(new DefaultResourceLoader());
        liquibase.afterPropertiesSet();
        owner = new JdbcTemplate(database);
    }

    @Test
    void everyGroupAndEveryLearningLinkThatExistedHasAPublicCodeOfItsOwn() {
        List<String> ofGroups = owner.queryForList("SELECT public_code FROM core.study_group", String.class);
        List<String> ofLinks = owner.queryForList("SELECT public_code FROM core.learning_link", String.class);

        assertThat(ofGroups).hasSize(1).allMatch(code -> code.matches(FORM_OF_A_PUBLIC_CODE));
        assertThat(ofLinks).hasSize(7).doesNotHaveDuplicates().allMatch(code -> code.matches(FORM_OF_A_PUBLIC_CODE));
    }

    @Test
    void aPublicCodeOfAnotherFormIsRejected() {
        for (String table : List.of("study_group", "learning_link")) {
            String change = "UPDATE core.%1$s SET public_code = '%2$s' WHERE id = (SELECT min(id) FROM core.%1$s)";
            // A code of the right form passes, so each refusal below comes from its one changed character.
            assertAccepted(change.formatted(table, "K7WQM2XR23"));
            // 0, 1, I, L, O and small letters are not in the alphabet; eight characters are a code of an invitation.
            for (String code : List.of(
                    "K7WQM2XR20",
                    "K7WQM2XR21",
                    "K7WQM2XR2I",
                    "K7WQM2XR2L",
                    "K7WQM2XR2O",
                    "K7WQM2XR2a",
                    "K7WQM2XR",
                    "K7WQM2XR234")) {
                assertRejected(change.formatted(table, code), "ck_" + table + "__public_code");
            }
        }
    }

    @Test
    void twoRowsCannotShareAPublicCode() {
        assertRejected("""
                INSERT INTO core.study_group (name, teacher_user_id, created_at, study_language_id, public_code)
                SELECT 'A group with a taken code', teacher_user_id, now(), study_language_id, public_code
                  FROM core.study_group WHERE id = %s
                """.formatted(THE_FIRST_GROUP), "uq_study_group__public_code");
        assertRejected("""
                UPDATE core.learning_link
                   SET public_code = (SELECT public_code FROM core.learning_link WHERE id = %s)
                 WHERE id = %s
                """.formatted(THE_FIRST_LINK, THE_LAST_LINK), "uq_learning_link__public_code");
    }

    @Test
    void aRowWithoutAPublicCodeIsRejected() {
        assertRejected("UPDATE core.study_group SET public_code = NULL WHERE id = " + THE_FIRST_GROUP, "public_code");
        assertRejected("UPDATE core.learning_link SET public_code = NULL WHERE id = " + THE_FIRST_LINK, "public_code");
    }

    @Test
    void whoRegisteredAsALearnerOrLearnsByALinkIsMarkedAsLearningAndWhoOnlyTeachesIsNot() {
        assertThat(learns("ben.learner@example.com")).isTrue();
        assertThat(learns("carla.learner@example.com")).isTrue();
        assertThat(learns("dan.learner@example.com")).isTrue();
        // Registered as a teacher and learns Russian on her own.
        assertThat(learns("eva.teacher@example.com")).isTrue();
        assertThat(learns("anna.teacher@example.com")).isFalse();
    }

    @Test
    void aUserAddedWithoutTheMarkDoesNotLearnAndTheReadingRoleSeesTheMark() {
        owner.update("""
                INSERT INTO core.app_user (email, password_hash, country_id, age_group, registration_role,
                                           interface_language_id, registered_at, time_zone)
                VALUES ('by-default@group-tables.test', 'not-a-hash',
                        (SELECT id FROM core.country WHERE code = 'LT'), 'adult', 'teacher',
                        (SELECT id FROM core.language WHERE code = 'en'), now(), 'Europe/Vilnius')
                """);
        try {
            assertThat(learns("by-default@group-tables.test")).isFalse();
        } finally {
            owner.update("DELETE FROM core.app_user WHERE email = 'by-default@group-tables.test'");
        }
        assertThat(owner.queryForObject(
                        "SELECT has_column_privilege('ilp_read', 'core.app_user', 'learns', 'SELECT')", Boolean.class))
                .isTrue();
    }

    @Test
    void theCodesOfInvitationsAreCountedAsAKindOfAttempt() {
        owner.update("""
                INSERT INTO core.failed_attempt (attempt_kind, subject_hash, failures, last_failure_at)
                VALUES ('invitation_code', '5ffed2e1bd56b37e3a974a269a1c26a9af87f6854ca60448473a729256ee040f', 1, now())
                """);
        try {
            Integer counted = owner.queryForObject(
                    "SELECT count(*) FROM core.failed_attempt WHERE attempt_kind = 'invitation_code'", Integer.class);
            assertThat(counted).isEqualTo(1);
        } finally {
            owner.update("DELETE FROM core.failed_attempt WHERE attempt_kind = 'invitation_code'");
        }
    }

    @Test
    void aGroupHasOneInvitationThatIsNotRevokedAndAnyNumberOfRevokedOnes() {
        // The test data hold one invitation of the group that is not revoked and one that is.
        assertRejected("""
                INSERT INTO core.invitation (study_group_id, code, valid_until)
                VALUES (%s, 'GROUP-TABLES-SECOND', now() + interval '14 days')
                """.formatted(THE_FIRST_GROUP), "uq_invitation__not_revoked");

        owner.update("""
                INSERT INTO core.invitation (study_group_id, code, valid_until, revoked_at) VALUES
                    (%1$s, 'GROUP-TABLES-REVOKED-1', now() + interval '14 days', now()),
                    (%1$s, 'GROUP-TABLES-REVOKED-2', now() + interval '14 days', now())
                """.formatted(THE_FIRST_GROUP));
        try {
            Integer revoked = owner.queryForObject(
                    "SELECT count(*) FROM core.invitation WHERE revoked_at IS NOT NULL", Integer.class);
            assertThat(revoked).isEqualTo(3);
        } finally {
            owner.update("DELETE FROM core.invitation WHERE code LIKE 'GROUP-TABLES-%'");
        }
    }

    @Test
    void aBreakLastsSomeTimeAndGoesAwayWithItsLink() {
        Long link = aClosedLinkOfDanWithAnnaInRussian();
        try {
            assertRejected(
                    "INSERT INTO core.learning_link_break (learning_link_id, started_at, ended_at)" + " VALUES (" + link
                            + ", TIMESTAMPTZ '2026-10-10 10:00Z', TIMESTAMPTZ '2026-10-10 10:00Z')",
                    "ck_learning_link_break__ended_after_started");
            addBreak(link, "2026-10-10 10:00Z", "2026-10-20 10:00Z");
        } finally {
            owner.update("DELETE FROM core.learning_link WHERE id = ?", link);
        }

        assertThat(owner.queryForObject(
                        "SELECT count(*) FROM core.learning_link_break WHERE learning_link_id = ?",
                        Integer.class,
                        link))
                .isZero();
    }

    @Test
    void theApplicationAddsAndReadsBreaksChangesNoneAndReadsTheAnswersThroughTheView() {
        assertThat(mayDo("ilp_write", "core.learning_link_break", "SELECT")).isTrue();
        assertThat(mayDo("ilp_write", "core.learning_link_break", "INSERT")).isTrue();
        assertThat(mayDo("ilp_write", "core.learning_link_break", "UPDATE")).isFalse();
        assertThat(mayDo("ilp_write", "core.learning_link_break", "DELETE")).isFalse();
        assertThat(mayDo("ilp_read", "core.learning_link_break", "SELECT")).isTrue();
        assertThat(mayDo("ilp_read", "core.learning_link_break", "INSERT")).isFalse();
        assertThat(mayDo("ilp_read", "core.v_answer_outside_breaks", "SELECT")).isTrue();
        assertThat(mayDo("ilp_write", "core.v_answer_outside_breaks", "SELECT")).isTrue();
    }

    @Test
    void theViewOfAnswersLeavesOutTheAnswersOfABreakAndThoseAfterTheEndOfTheLink() {
        Long link = aClosedLinkOfDanWithAnnaInRussian();
        try {
            addBreak(link, "2026-10-10 10:00Z", "2026-10-20 10:00Z");
            for (String moment : List.of(
                    "2026-10-05 10:00:00Z",
                    "2026-10-10 10:00:00Z",
                    "2026-10-20 09:59:59Z",
                    "2026-10-20 10:00:00Z",
                    "2026-10-31 09:59:59Z",
                    "2026-10-31 10:00:00Z")) {
                owner.update("""
                        INSERT INTO core.answer (task_id, learning_link_id, content, result, attempt_number,
                                                 response_time_ms, active_time_ms, answered_at)
                        VALUES ((SELECT min(id) FROM core.task), ?, '{}', 'correct', 1, 1000, 1000, ?::timestamptz)
                        """, link, moment);
            }

            assertThat(answersInTheViewOf(link))
                    .containsExactly("2026-10-05 10:00:00", "2026-10-20 10:00:00", "2026-10-31 09:59:59");

            owner.update("UPDATE core.learning_link SET ended_at = NULL WHERE id = ?", link);
            assertThat(answersInTheViewOf(link))
                    .containsExactly(
                            "2026-10-05 10:00:00", "2026-10-20 10:00:00", "2026-10-31 09:59:59", "2026-10-31 10:00:00");
        } finally {
            owner.update("DELETE FROM core.learning_link WHERE id = ?", link);
        }
    }

    // Closed: an open link of the same learner, teacher and language would meet one of the test data.
    private static Long aClosedLinkOfDanWithAnnaInRussian() {
        return owner.queryForObject("""
                INSERT INTO core.learning_link (link_kind, learner_user_id, teacher_user_id, started_at, ended_at,
                                                study_language_id, level_decision_mode, adaptation_decision_mode,
                                                queue_decision_mode, public_code)
                VALUES ('with_teacher',
                        (SELECT id FROM core.app_user WHERE email = 'dan.learner@example.com'),
                        (SELECT id FROM core.app_user WHERE email = 'anna.teacher@example.com'),
                        TIMESTAMPTZ '2026-10-01 10:00Z', TIMESTAMPTZ '2026-10-31 10:00Z',
                        (SELECT id FROM core.language WHERE code = 'ru'), 'self', 'self', 'self', 'GRPTBVW234')
                RETURNING id
                """, Long.class);
    }

    private static void addBreak(Long link, String startedAt, String endedAt) {
        owner.update(
                "INSERT INTO core.learning_link_break (learning_link_id, started_at, ended_at)"
                        + " VALUES (?, ?::timestamptz, ?::timestamptz)",
                link,
                startedAt,
                endedAt);
    }

    private static List<String> answersInTheViewOf(Long link) {
        return owner.queryForList(
                "SELECT to_char(answered_at AT TIME ZONE 'UTC', 'YYYY-MM-DD HH24:MI:SS')"
                        + " FROM core.v_answer_outside_breaks WHERE learning_link_id = ? ORDER BY answered_at",
                String.class,
                link);
    }

    private static Boolean mayDo(String role, String table, String action) {
        return owner.queryForObject("SELECT has_table_privilege(?, ?, ?)", Boolean.class, role, table, action);
    }

    // The change is undone at once: the database stays as the test found it.
    private static void assertAccepted(String statement) {
        try (Connection connection = owner.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try (Statement change = connection.createStatement()) {
                assertThat(change.executeUpdate(statement)).isEqualTo(1);
            } finally {
                connection.rollback();
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void assertRejected(String statement, String nameInTheRefusal) {
        assertThatThrownBy(() -> owner.update(statement))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(nameInTheRefusal);
    }

    private static Boolean learns(String email) {
        return owner.queryForObject("SELECT learns FROM core.app_user WHERE email = ?", Boolean.class, email);
    }
}
