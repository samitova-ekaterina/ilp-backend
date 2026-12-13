package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestPeople;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.users.service.Learning;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

class LearningSwitchIT extends IntegrationTestBase {

    private static final String ME = "/api/v1/users/me";

    private static final String LEARNING = "/api/v1/users/me/learning";

    @Autowired
    private MockMvc mockMvc;

    private TestPeople people;

    @BeforeEach
    void thePeopleOfTheTestHaveTheirDomain() {
        people = new TestPeople(mockMvc, "learning-switch.test");
    }

    @AfterEach
    void removeThePeople() {
        people.removeAll();
    }

    @Test
    void aTeacherBeginsToLearnBothDevicesSeeTheRoleAndASecondSwitchWritesNoEvent() throws Exception {
        Cookie olga = people.onlyTeacher("olga");
        Cookie onAnotherDevice = people.signIn("olga");
        people.send(get(ME), onAnotherDevice, null).andExpect(jsonPath("$.roles", contains("teacher")));

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            people.send(put(LEARNING), olga, null).andExpect(status().isNoContent());
            people.send(put(LEARNING), olga, null).andExpect(status().isNoContent());

            assertThat(log.lines()).containsExactly("INFO learning-start: user " + people.idOf("olga"));
        }
        people.send(get(ME), olga, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", contains("teacher", "learner")));
        people.send(get(ME), onAnotherDevice, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", contains("teacher", "learner")));
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT learns FROM core.app_user WHERE email = ?",
                                Boolean.class,
                                people.emailOf("olga")))
                .isTrue();
    }

    @Test
    void aLearnerKeepsTheRoleAndTheSwitchWritesNoEvent() throws Exception {
        Cookie anna = people.learner("anna");

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            people.send(put(LEARNING), anna, null).andExpect(status().isNoContent());

            assertThat(log.lines()).isEmpty();
        }
        people.send(get(ME), anna, null).andExpect(jsonPath("$.roles", contains("learner")));
    }

    @Test
    void theSwitchRequiresSignIn() throws Exception {
        people.send(put(LEARNING), null, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }
}
