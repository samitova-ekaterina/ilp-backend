package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@ExtendWith(OutputCaptureExtension.class)
class GroupEventsInTheLogIT extends IntegrationTestBase {

    private static final String GROUPS = "/api/v1/groups";

    private static final String GROUP_NAME = "Tuesday evening at the lake";

    private static final String TEACHER_NAME = "Boris Brightwater";

    private static final String LEARNER_NAME = "Carl Moonfield";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    private TestPeople people;

    // The code of the invitation and the short values of the group and the link, as the steps saw them.
    private final List<String> values = new ArrayList<>();

    @BeforeEach
    void thePeopleOfTheTestHaveTheirDomain() {
        people = new TestPeople(mockMvc, "group-events-in-the-log.test");
    }

    @AfterEach
    void removeThePeopleAndTheirCounts() {
        people.removeAll();
        // The counts are kept by the address: the next test signs the same people up again.
        asOwner().update("DELETE FROM core.failed_attempt WHERE attempt_kind = 'invitation_code'");
    }

    @Test
    void everyStepOfAGroupIsAnEventOrARefusalWithTheNumberOfTheUser(CapturedOutput output) throws Exception {
        makeEveryStep();

        assertThat(output).contains("group-create: user " + people.idOf("boris"));
        assertThat(output).contains("group-join: user " + people.idOf("carl"));
        assertThat(output).contains("learning-start: user " + people.idOf("carl"));
        assertThat(output).contains("learning-start: user " + people.idOf("olga"));
        assertThat(output).contains("group-access refused: auth.forbidden, user " + people.idOf("carl"));
        assertThat(output).contains("invitation-code refused: auth.too-many-attempts, user " + people.idOf("anna"));
    }

    @Test
    void neitherANameNorAnAddressNorACodeNorAShortValueGetsIntoTheLog(CapturedOutput output) throws Exception {
        makeEveryStep();

        assertThat(values).hasSize(3);
        assertThat(output)
                .doesNotContain("group-events-in-the-log.test")
                .doesNotContain("Brightwater")
                .doesNotContain("Moonfield")
                .doesNotContain(GROUP_NAME)
                .doesNotContain(values.get(0))
                .doesNotContain(values.get(1))
                .doesNotContain(values.get(2));
    }

    // Through the API, as the screen sends the requests: the log is checked as the running server writes it.
    private void makeEveryStep() throws Exception {
        Cookie boris = people.teacher("boris");
        Cookie carl = people.onlyTeacher("carl");
        Cookie anna = people.learner("anna");
        Cookie olga = people.onlyTeacher("olga");
        JsonNode group = json(people.send(
                        post(GROUPS),
                        boris,
                        Map.of("name", GROUP_NAME, "studyLanguage", "en", "displayName", TEACHER_NAME))
                .andExpect(status().isCreated())
                .andReturn());
        String id = group.path("id").asText();
        String code = group.path("invitation").path("code").asText();
        JsonNode membership =
                json(people.send(post("/api/v1/memberships"), carl, Map.of("code", code, "displayName", LEARNER_NAME))
                        .andExpect(status().isCreated())
                        .andReturn());
        values.addAll(List.of(code, id, membership.path("learningLinkId").asText()));

        people.send(get(GROUPS + "/" + id), carl, null).andExpect(status().isNotFound());
        people.send(delete(GROUPS + "/" + id + "/membership"), carl, null).andExpect(status().isNoContent());
        for (int attempt = 1; attempt <= 3; attempt++) {
            people.send(post("/api/v1/invitation-previews"), anna, Map.of("code", "NNNNNNNN"))
                    .andExpect(status().isBadRequest());
        }
        people.send(post("/api/v1/invitation-previews"), anna, Map.of("code", code))
                .andExpect(status().isTooManyRequests());
        people.send(put("/api/v1/users/me/learning"), olga, null).andExpect(status().isNoContent());
    }

    private static JsonNode json(MvcResult answer) throws Exception {
        return JSON.readTree(answer.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
