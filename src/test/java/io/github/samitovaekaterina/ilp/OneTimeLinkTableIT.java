package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class OneTimeLinkTableIT extends IntegrationTestBase {

    private static final String EMAIL = "owner@one-time-link.test";

    private static final String ADD_LINK = """
            INSERT INTO core.one_time_link (app_user_id, purpose, token_hash, created_at, expires_at)
            VALUES ((SELECT id FROM core.app_user WHERE email = ?), ?, ?, now(), now() + CAST(? AS interval))
            """;

    @BeforeEach
    void addTheOwnerOfTheLinks() {
        asOwner().update("""
                        INSERT INTO core.app_user (email, password_hash, country_id, age_group, registration_role,
                                                   interface_language_id, registered_at, time_zone)
                        VALUES (?, 'not-a-hash', (SELECT id FROM core.country WHERE code = 'LT'), 'adult', 'learner',
                                (SELECT id FROM core.language WHERE code = 'en'), now(), 'Europe/Vilnius')
                        """, EMAIL);
    }

    @AfterEach
    void removeTheOwnerOfTheLinks() {
        asOwner().update("DELETE FROM core.app_user WHERE email = ?", EMAIL);
    }

    @Test
    void aLinkWithAnUnknownPurposeIsRejected() {
        assertThatThrownBy(() -> addLink("something_else", "hash-1", "1 day"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_one_time_link__purpose");
    }

    @Test
    void theSameValueCannotStandInTwoLinks() {
        addLink("email_confirmation", "hash-1", "1 day");

        assertThatThrownBy(() -> addLink("password_reset", "hash-1", "1 day"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_one_time_link__token_hash");
    }

    @Test
    void aLinkCannotExpireBeforeItIsCreated() {
        assertThatThrownBy(() -> addLink("password_reset", "hash-1", "-1 minute"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_one_time_link__expires_after_created");
    }

    @Test
    void theLinksOfAUserAreRemovedWithTheUser() {
        addLink("email_confirmation", "hash-1", "1 day");
        addLink("password_reset", "hash-2", "1 hour");
        assertThat(links()).isEqualTo(2);

        asOwner().update("DELETE FROM core.app_user WHERE email = ?", EMAIL);

        assertThat(links()).isZero();
    }

    @Test
    void theApplicationReadsAddsAndChangesLinksAndTheReadingRoleSeesNone() {
        assertThat(mayDo("ilp_write", "SELECT")).isTrue();
        assertThat(mayDo("ilp_write", "INSERT")).isTrue();
        assertThat(mayDo("ilp_write", "UPDATE")).isTrue();
        // Nothing deletes a link yet, so the application has no right to: it appears together with that code.
        assertThat(mayDo("ilp_write", "DELETE")).isFalse();
        assertThat(mayDo("ilp_read", "SELECT")).isFalse();
    }

    private static void addLink(String purpose, String tokenHash, String lifetime) {
        asOwner().update(ADD_LINK, EMAIL, purpose, tokenHash, lifetime);
    }

    private static Integer links() {
        return asOwner().queryForObject("SELECT count(*) FROM core.one_time_link", Integer.class);
    }

    private static Boolean mayDo(String role, String action) {
        return asOwner()
                .queryForObject("SELECT has_table_privilege(?, 'core.one_time_link', ?)", Boolean.class, role, action);
    }
}
