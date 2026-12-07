package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class AppUserRegistrationColumnsIT extends IntegrationTestBase {

    private static final String ADD_USER = """
            INSERT INTO core.app_user (email, password_hash, country_id, age_group, registration_role,
                                       interface_language_id, registered_at, time_zone, teaches, adult_from)
            VALUES (?, 'not-a-hash', (SELECT id FROM core.country WHERE code = 'LT'), ?, 'learner',
                    (SELECT id FROM core.language WHERE code = 'en'), now(), 'Europe/Vilnius', ?, CAST(? AS date))
            """;

    @AfterEach
    void removeTheAddedUsers() {
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@registration-columns.test'");
    }

    @Test
    void aUserOfTheAgeGroup14To17CannotBeMarkedAsTeaching() {
        assertThatThrownBy(() -> addUser("young-teacher", "14-17", true, "2028-03-01"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_app_user__teaches_only_adult");
    }

    @Test
    void anAdultCannotHaveAMonthOfComingOfAge() {
        assertThatThrownBy(() -> addUser("adult-with-month", "adult", false, "2028-03-01"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_app_user__adult_from_only_minor");
    }

    @Test
    void theMonthOfComingOfAgeIsKeptAsItsFirstDayOnly() {
        assertThatThrownBy(() -> addUser("day-inside-month", "14-17", false, "2028-03-15"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_app_user__adult_from_first_day");
    }

    @Test
    void aTeachingAdultAndAYoungLearnerWithAMonthOfComingOfAgeAreAccepted() {
        addUser("teaching-adult", "adult", true, null);
        addUser("young-learner", "14-17", false, "2028-03-01");

        Integer added = asOwner()
                .queryForObject(
                        "SELECT count(*) FROM core.app_user WHERE email LIKE '%@registration-columns.test'",
                        Integer.class);
        assertThat(added).isEqualTo(2);
    }

    @Test
    void aNewUserDoesNotTeachAndHasNoConfirmedEmailUnlessToldOtherwise() {
        asOwner().update("""
                        INSERT INTO core.app_user (email, password_hash, country_id, age_group, registration_role,
                                                   interface_language_id, registered_at, time_zone)
                        VALUES ('by-default@registration-columns.test', 'not-a-hash',
                                (SELECT id FROM core.country WHERE code = 'LT'), 'adult', 'learner',
                                (SELECT id FROM core.language WHERE code = 'en'), now(), 'Europe/Vilnius')
                        """);

        Map<String, Object> stored = asOwner()
                .queryForMap("SELECT teaches, email_confirmed_at, adult_from FROM core.app_user"
                        + " WHERE email = 'by-default@registration-columns.test'");
        assertThat(stored.get("teaches")).isEqualTo(false);
        assertThat(stored.get("email_confirmed_at")).isNull();
        assertThat(stored.get("adult_from")).isNull();
    }

    @Test
    void theReadingRoleSeesTheNewColumnsExceptTheMonthOfComingOfAge() {
        assertThat(theReadingRoleMayRead("teaches")).isTrue();
        assertThat(theReadingRoleMayRead("email_confirmed_at")).isTrue();
        assertThat(theReadingRoleMayRead("adult_from")).isFalse();
    }

    private static void addUser(String name, String ageGroup, boolean teaches, String adultFrom) {
        asOwner().update(ADD_USER, name + "@registration-columns.test", ageGroup, teaches, adultFrom);
    }

    private static Boolean theReadingRoleMayRead(String column) {
        return asOwner()
                .queryForObject(
                        "SELECT has_column_privilege('ilp_read', 'core.app_user', ?, 'SELECT')", Boolean.class, column);
    }
}
