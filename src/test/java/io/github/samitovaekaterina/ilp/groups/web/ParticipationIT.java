package io.github.samitovaekaterina.ilp.groups.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestLocks;
import io.github.samitovaekaterina.ilp.TestPeople;
import io.github.samitovaekaterina.ilp.groups.repository.LearningLinkRepository;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;

class ParticipationIT extends IntegrationTestBase {

    private static final String GROUPS = "/api/v1/groups";

    private static final String MEMBERSHIPS = "/api/v1/memberships";

    private static final String MY_LINKS = "/api/v1/learning-links";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LearningLinkRepository learningLinkRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TestPeople people;

    private TestLocks locks;

    private Cookie boris;

    private Cookie anna;

    @BeforeEach
    void aTeacherAndALearnerAreSignedIn() throws Exception {
        people = new TestPeople(mockMvc, "participation.test");
        locks = new TestLocks(transactionManager);
        boris = people.teacher("boris");
        anna = people.learner("anna");
    }

    @AfterEach
    void removeThePeopleAndStopTheThreads() {
        locks.close();
        people.removeAll();
        // The counts are kept by the address: the next test signs the same people up again.
        asOwner().update("DELETE FROM core.failed_attempt WHERE attempt_kind = 'invitation_code'");
    }

    @Test
    void leavingTheLastGroupEndsTheLinkAndComingBackGoesOnWithTheSameLinkAndABreak() throws Exception {
        JsonNode group = create("Tuesday evening");
        String link = join(anna, "Anna", group);

        people.send(delete(GROUPS + "/" + idOf(group) + "/membership"), anna, null)
                .andExpect(status().isNoContent());

        assertThat(stateOf(link)).isEqualTo("ended, access none, memberships 0 of 1, breaks 0");
        people.send(get(MY_LINKS), anna, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        // A time of access after the end, as a later step gives it: coming back takes it away.
        asOwner()
                .update(
                        "UPDATE core.learning_link SET access_until = (ended_at AT TIME ZONE 'UTC')::date + 30"
                                + " WHERE public_code = ?",
                        link);

        assertThat(join(anna, "Anna", group)).isEqualTo(link);

        assertThat(stateOf(link)).isEqualTo("open, access none, memberships 1 of 2, breaks 1");
        assertThat(asOwner().queryForObject("""
                                SELECT (b.started_at = m.left_at) || ' ' || (b.ended_at = n.joined_at)
                                  FROM core.learning_link_break b
                                  JOIN core.learning_link ll ON ll.id = b.learning_link_id
                                  JOIN core.group_membership m ON m.learning_link_id = ll.id AND m.left_at IS NOT NULL
                                  JOIN core.group_membership n ON n.learning_link_id = ll.id AND n.left_at IS NULL
                                 WHERE ll.public_code = ?
                                """, String.class, link)).isEqualTo("true true");
    }

    @Test
    void leavingOneOfTwoGroupsKeepsTheLinkAndMyLinksShowTheOtherGroup() throws Exception {
        JsonNode tuesday = create("Tuesday evening");
        JsonNode thursday = create("Thursday morning");
        String link = join(anna, "Anna", tuesday);
        join(anna, "Anna", thursday);

        people.send(delete(GROUPS + "/" + idOf(tuesday) + "/membership"), anna, null)
                .andExpect(status().isNoContent());

        assertThat(stateOf(link)).isEqualTo("open, access none, memberships 1 of 2, breaks 0");
        JsonNode mine = json(people.send(get(MY_LINKS), anna, null)
                .andExpect(status().isOk())
                .andReturn());
        assertThat(mine.size()).isEqualTo(1);
        assertThat(fieldsOf(mine.get(0)))
                .containsExactly("id", "kind", "studyLanguage", "teacherName", "startedAt", "groups");
        assertThat(mine.get(0).path("id").asText()).isEqualTo(link);
        assertThat(mine.get(0).path("kind").asText()).isEqualTo("with_teacher");
        assertThat(mine.get(0).path("teacherName").asText()).isEqualTo("Boris");
        assertThat(mine.get(0).path("groups").toString())
                .isEqualTo("[{\"id\":\"" + idOf(thursday) + "\",\"name\":\"Thursday morning\"}]");
    }

    @Test
    void aTeacherSeesTheLearnersWithoutTheirAddressesAndRemovesOne() throws Exception {
        JsonNode group = create("Tuesday evening");
        String link = join(anna, "Anna", group);
        String id = idOf(group);

        JsonNode seen = json(people.send(get(GROUPS + "/" + id), boris, null)
                .andExpect(status().isOk())
                .andReturn());
        assertThat(seen.path("members").size()).isEqualTo(1);
        assertThat(fieldsOf(seen.path("members").get(0))).containsExactly("id", "displayName", "joinedAt");
        assertThat(seen.path("members").get(0).path("id").asText()).isEqualTo(link);
        assertThat(seen.path("members").get(0).path("displayName").asText()).isEqualTo("Anna");
        assertThat(seen.toString()).doesNotContain(people.emailOf("anna"));
        people.send(get(GROUPS), boris, null)
                .andExpect(jsonPath("$[0].memberCount").value(1));

        people.send(delete(GROUPS + "/" + id + "/members/" + link), boris, null).andExpect(status().isNoContent());
        people.send(delete(GROUPS + "/" + id + "/members/" + link), boris, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("common.not-found"));

        assertThat(stateOf(link)).isEqualTo("ended, access none, memberships 0 of 1, breaks 0");
        people.send(get(GROUPS + "/" + id), boris, null)
                .andExpect(jsonPath("$.members.length()").value(0));
        people.send(get(GROUPS), boris, null)
                .andExpect(jsonPath("$[0].memberCount").value(0));
    }

    @Test
    void anotherTeacherAndALearnerCannotRemoveAMemberAndAStrangerCannotLeave() throws Exception {
        Cookie carl = people.teacher("carl");
        Cookie dana = people.learner("dana");
        JsonNode group = create("Tuesday evening");
        String link = join(anna, "Anna", group);
        String id = idOf(group);

        people.send(delete(GROUPS + "/" + id + "/members/" + link), carl, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("common.not-found"));
        people.send(delete(GROUPS + "/" + id + "/members/" + link), anna, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("auth.forbidden"));
        people.send(delete(GROUPS + "/" + id + "/membership"), dana, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("common.not-found"));
        people.send(delete(GROUPS + "/NNNNNNNNNN/membership"), anna, null).andExpect(status().isNotFound());

        assertThat(stateOf(link)).isEqualTo("open, access none, memberships 1 of 1, breaks 0");
    }

    @Test
    void myLearningLinksAreOnlyMineAndAPersonWithoutLinksHasNone() throws Exception {
        Cookie dana = people.learner("dana");
        JsonNode group = create("Tuesday evening");
        String ofAnna = join(anna, "Anna", group);
        join(dana, "Dana", group);

        people.send(get(MY_LINKS), anna, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(ofAnna));
        people.send(get(MY_LINKS), boris, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        people.send(get(MY_LINKS), null, null).andExpect(status().isUnauthorized());
    }

    @Test
    void twoLeavingsOfTheTwoLastGroupsAtOnceGoOneAfterTheOtherAndEndTheLink() throws Exception {
        JsonNode tuesday = create("Tuesday evening");
        JsonNode thursday = create("Thursday morning");
        String link = join(anna, "Anna", tuesday);
        join(anna, "Anna", thursday);
        Long linkId =
                asOwner().queryForObject("SELECT id FROM core.learning_link WHERE public_code = ?", Long.class, link);
        Future<?> holder = locks.holdTheRowAfter(() -> learningLinkRepository.lockById(linkId));

        Future<ResultActions> first =
                locks.meanwhile(() -> people.send(delete(GROUPS + "/" + idOf(tuesday) + "/membership"), anna, null));
        Future<ResultActions> second =
                locks.meanwhile(() -> people.send(delete(GROUPS + "/" + idOf(thursday) + "/membership"), anna, null));

        // Both have locked their groups and stand at the locked link: neither has ended its membership yet.
        locks.waitUntilWaiting(2);
        assertThat(first).isNotDone();
        assertThat(second).isNotDone();
        locks.letTheFirstFinish();
        holder.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS).andExpect(status().isNoContent());
        second.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS).andExpect(status().isNoContent());

        assertThat(stateOf(link)).isEqualTo("ended, access none, memberships 0 of 2, breaks 0");
    }

    private JsonNode create(String name) throws Exception {
        return json(
                people.send(post(GROUPS), boris, Map.of("name", name, "studyLanguage", "en", "displayName", "Boris"))
                        .andExpect(status().isCreated())
                        .andReturn());
    }

    private String join(Cookie person, String name, JsonNode group) throws Exception {
        String code = group.path("invitation").path("code").asText();
        return json(people.send(post(MEMBERSHIPS), person, Map.of("code", code, "displayName", name))
                        .andExpect(status().is2xxSuccessful())
                        .andReturn())
                .path("learningLinkId")
                .asText();
    }

    // Whether the link is open, whether it has time of access, its memberships that go on of all, and its breaks.
    private static String stateOf(String link) {
        return asOwner().queryForObject("""
                        SELECT CASE WHEN ll.ended_at IS NULL THEN 'open' ELSE 'ended' END
                               || ', access ' || coalesce(ll.access_until::text, 'none')
                               || ', memberships '
                               || (SELECT count(*) FROM core.group_membership m
                                    WHERE m.learning_link_id = ll.id AND m.left_at IS NULL)
                               || ' of ' || (SELECT count(*) FROM core.group_membership m
                                              WHERE m.learning_link_id = ll.id)
                               || ', breaks ' || (SELECT count(*) FROM core.learning_link_break b
                                                   WHERE b.learning_link_id = ll.id)
                          FROM core.learning_link ll WHERE ll.public_code = ?
                        """, String.class, link);
    }

    private static String idOf(JsonNode group) {
        return group.path("id").asText();
    }

    private static JsonNode json(MvcResult answer) throws Exception {
        return JSON.readTree(answer.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static List<String> fieldsOf(JsonNode node) {
        return node.properties().stream().map(Map.Entry::getKey).toList();
    }
}
