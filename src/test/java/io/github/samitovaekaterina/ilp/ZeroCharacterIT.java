package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

class ZeroCharacterIT extends IntegrationTestBase {

    private static final String GROUPS = "/api/v1/groups";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    private TestUsers users;

    @BeforeEach
    void prepareTheUsers() {
        users = new TestUsers(mockMvc, "zero-character.test");
    }

    @AfterEach
    void removeTheUsers() {
        users.removeAll();
    }

    @Test
    void aSignInWithTheZeroCharacterInTheAddressIsAnsweredAsABodyThatCannotBeRead() throws Exception {
        Map<String, String> form = Map.of("email", "anna\u0000@zero-character.test", "password", TestUsers.PASSWORD);

        refusedAsABodyThatCannotBeRead(users.send(post("/api/v1/sessions"), null, form));
    }

    @Test
    void aGroupNamedWithTheZeroCharacterIsRefusedAndNothingIsSaved() throws Exception {
        Cookie boris = users.onlyTeacher("boris");

        refusedAsABodyThatCannotBeRead(users.send(post(GROUPS), boris, group("Tues\u0000day")));

        assertThat(groupsOf("boris")).isZero();
        assertThat(nameOf("boris")).isNull();
    }

    @Test
    void aJoiningWithTheZeroCharacterInTheNameIsRefusedAndNothingIsSaved() throws Exception {
        Cookie carl = users.onlyTeacher("carl");
        String code = codeOfANewGroup(users.onlyTeacher("boris"));

        refusedAsABodyThatCannotBeRead(
                users.send(post("/api/v1/memberships"), carl, Map.of("code", code, "displayName", "Ca\u0000rl")));

        assertThat(learns("carl")).isFalse();
        assertThat(nameOf("carl")).isNull();
        assertThat(linksOf("carl")).isZero();
        assertThat(membershipsOf("carl")).isZero();
    }

    private static void refusedAsABodyThatCannotBeRead(ResultActions answer) throws Exception {
        answer.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("common.bad-request"))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    private static Map<String, String> group(String name) {
        return Map.of("name", name, "studyLanguage", "en", "displayName", "Boris");
    }

    private String codeOfANewGroup(Cookie teacher) throws Exception {
        MvcResult created = users.send(post(GROUPS), teacher, group("Tuesday evening"))
                .andExpect(status().isCreated())
                .andReturn();
        return JSON.readTree(created.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("invitation")
                .path("code")
                .asText();
    }

    private Integer groupsOf(String teacher) {
        return asOwner()
                .queryForObject(
                        "SELECT count(*) FROM core.study_group WHERE teacher_user_id = ?",
                        Integer.class,
                        users.idOf(teacher));
    }

    private Boolean learns(String user) {
        return asOwner()
                .queryForObject("SELECT learns FROM core.app_user WHERE email = ?", Boolean.class, users.emailOf(user));
    }

    private String nameOf(String user) {
        return asOwner()
                .queryForObject(
                        "SELECT display_name FROM core.app_user WHERE email = ?", String.class, users.emailOf(user));
    }

    private Integer linksOf(String user) {
        return asOwner()
                .queryForObject(
                        "SELECT count(*) FROM core.learning_link WHERE learner_user_id = ?",
                        Integer.class,
                        users.idOf(user));
    }

    private Integer membershipsOf(String user) {
        return asOwner()
                .queryForObject(
                        "SELECT count(*) FROM core.group_membership m"
                                + " JOIN core.learning_link ll ON ll.id = m.learning_link_id"
                                + " WHERE ll.learner_user_id = ?",
                        Integer.class,
                        users.idOf(user));
    }
}
