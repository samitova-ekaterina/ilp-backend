package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ErasureRemovesSessionsIT extends IntegrationTestBase {

    private static final String ERASED = "erased@erasure-sessions.test";

    private static final String STAYS = "stays@erasure-sessions.test";

    private static final String ADD_USER = """
            INSERT INTO core.app_user (email, password_hash, country_id, age_group, registration_role,
                                       interface_language_id, registered_at, time_zone)
            VALUES (?, 'not-a-hash', (SELECT id FROM core.country WHERE code = 'LT'), 'adult', 'learner',
                    (SELECT id FROM core.language WHERE code = 'en'), now(), 'Europe/Vilnius')
            """;

    // Filed under the number of the user, as the application files the session of a signed-in person.
    private static final String ADD_SESSION = """
            INSERT INTO core.spring_session (primary_id, session_id, creation_time, last_access_time,
                                             max_inactive_interval, expiry_time, principal_name)
            SELECT gen_random_uuid()::text, gen_random_uuid()::text, 0, 0, 1800, 9999999999999, id::text
              FROM core.app_user WHERE email = ?
            """;

    private Long request;

    @BeforeEach
    void twoPeopleAreSignedIn() {
        asOwner().update(ADD_USER, ERASED);
        asOwner().update(ADD_USER, STAYS);
        asOwner().update(ADD_SESSION, ERASED);
        asOwner().update(ADD_SESSION, ERASED);
        asOwner().update(ADD_SESSION, STAYS);
        asOwner().update("""
                        INSERT INTO core.spring_session_attributes (session_primary_id, attribute_name, attribute_bytes)
                        SELECT primary_id, 'who-is-signed-in', 'x'::bytea FROM core.spring_session
                        """);
    }

    @AfterEach
    void removeWhatTheTestAdded() {
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@erasure-sessions.test'");
        asOwner().update("DELETE FROM core.erasure_request WHERE id = ?", request);
    }

    @Test
    void theErasureOfAnAccountRemovesEverySessionOfThatPersonAndNoSessionOfAnyoneElse() {
        request = asOwner().queryForObject("""
                        INSERT INTO core.erasure_request (app_user_id, requested_at, confirm_by, confirmed_at,
                                                          status, scope)
                        SELECT id, now(), now() + interval '1 day', now(), 'confirmed', 'everything'
                          FROM core.app_user WHERE email = ?
                        RETURNING id
                        """, Long.class, ERASED);

        asOwner().update("CALL core.erase_personal_data(?)", request);

        assertThat(asOwner()
                        .queryForObject("SELECT count(*) FROM core.app_user WHERE email = ?", Integer.class, ERASED))
                .isZero();
        // One session and its one remembered value are left: those of the person who stays.
        assertThat(asOwner().queryForObject("SELECT count(*) FROM core.spring_session", Integer.class))
                .isEqualTo(1);
        assertThat(asOwner().queryForObject("SELECT count(*) FROM core.spring_session_attributes", Integer.class))
                .isEqualTo(1);
        assertThat(asOwner().queryForObject("""
                        SELECT count(*) FROM core.spring_session s
                          JOIN core.app_user u ON u.id::text = s.principal_name
                         WHERE u.email = ?
                        """, Integer.class, STAYS)).isEqualTo(1);
    }
}
