package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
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

    private TestUsers users;

    @BeforeEach
    void theUsersOfTheTestHaveTheirDomain() {
        users = new TestUsers(mockMvc, "learning-switch.test");
    }

    @AfterEach
    void removeTheUsers() {
        users.removeAll();
    }

    @Test
    void aTeacherBeginsToLearnBothDevicesSeeTheRoleAndASecondSwitchWritesNoEvent() throws Exception {
        Cookie olga = users.onlyTeacher("olga");
        Cookie onAnotherDevice = users.signIn("olga");
        users.send(get(ME), onAnotherDevice, null).andExpect(jsonPath("$.roles", contains("teacher")));

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            users.send(put(LEARNING), olga, null).andExpect(status().isNoContent());
            users.send(put(LEARNING), olga, null).andExpect(status().isNoContent());

            assertThat(log.lines()).containsExactly("INFO learning-start: user " + users.idOf("olga"));
        }
        users.send(get(ME), olga, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", contains("teacher", "learner")));
        users.send(get(ME), onAnotherDevice, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", contains("teacher", "learner")));
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT learns FROM core.app_user WHERE email = ?",
                                Boolean.class,
                                users.emailOf("olga")))
                .isTrue();
    }

    @Test
    void aLearnerKeepsTheRoleAndTheSwitchWritesNoEvent() throws Exception {
        Cookie anna = users.learner("anna");

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            users.send(put(LEARNING), anna, null).andExpect(status().isNoContent());

            assertThat(log.lines()).isEmpty();
        }
        users.send(get(ME), anna, null).andExpect(jsonPath("$.roles", contains("learner")));
    }

    @Test
    void theSwitchRequiresSignIn() throws Exception {
        users.send(put(LEARNING), null, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }
}
