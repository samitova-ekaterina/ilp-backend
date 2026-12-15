package io.github.samitovaekaterina.ilp.groups.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestLocks;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.groups.service.TeacherGroups;
import io.github.samitovaekaterina.ilp.users.repository.AppUserRepository;
import io.github.samitovaekaterina.ilp.users.service.Learning;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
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

class JoiningIT extends IntegrationTestBase {

    private static final String GROUPS = "/api/v1/groups";

    private static final String PREVIEWS = "/api/v1/invitation-previews";

    private static final String MEMBERSHIPS = "/api/v1/memberships";

    private static final String SHORT_VALUE = "[2-9A-HJKMNP-Z]{10}";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TeacherGroups teacherGroups;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TestUsers users;

    private TestLocks locks;

    private Cookie boris;

    private Cookie anna;

    @BeforeEach
    void aTeacherAndALearnerAreSignedIn() throws Exception {
        users = new TestUsers(mockMvc, "joining.test");
        locks = new TestLocks(transactionManager);
        boris = users.teacher("boris");
        anna = users.learner("anna");
    }

    @AfterEach
    void removeTheUsersAndTheirCountsAndStopTheThreads() {
        locks.close();
        users.removeAll();
        // The counts are kept by the address: the next test signs the same users up again.
        asOwner().update("DELETE FROM core.failed_attempt WHERE attempt_kind = 'invitation_code'");
    }

    @Test
    void aLearnerSeesTheInvitationJoinsWithANewLinkAndASecondJoiningSavesOnlyTheName() throws Exception {
        JsonNode group = create(boris, "Tuesday evening");
        String id = group.path("id").asText();
        String code = codeOf(group);

        MvcResult shown = users.send(
                        post(PREVIEWS), anna, Map.of("code", code.substring(0, 4) + "-" + code.substring(4)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(json(shown).toString())
                .isEqualTo("{\"groupName\":\"Tuesday evening\",\"teacherName\":\"Boris\",\"studyLanguage\":\"en\"}");

        MvcResult joined = users.send(
                        post(MEMBERSHIPS), anna, Map.of("code", code.toLowerCase(Locale.ROOT), "displayName", "Anna"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", GROUPS + "/" + id + "/membership"))
                .andReturn();
        JsonNode membership = json(joined);
        assertThat(fieldsOf(membership)).containsExactly("groupId", "groupName", "teacherName", "learningLinkId");
        assertThat(membership.path("groupId").asText()).isEqualTo(id);
        assertThat(membership.path("groupName").asText()).isEqualTo("Tuesday evening");
        assertThat(membership.path("teacherName").asText()).isEqualTo("Boris");
        String link = membership.path("learningLinkId").asText();
        assertThat(link).matches(SHORT_VALUE);
        assertThat(asOwner().queryForObject("""
                                SELECT count(*) FROM core.learning_link ll
                                  JOIN core.group_membership m ON m.learning_link_id = ll.id
                                  JOIN core.study_group g ON g.id = m.study_group_id
                                 WHERE ll.public_code = ? AND g.public_code = ? AND ll.link_kind = 'with_teacher'
                                   AND ll.learner_user_id = ? AND ll.teacher_user_id = ? AND ll.ended_at IS NULL
                                   AND ll.study_language_id = g.study_language_id AND ll.course_id IS NULL
                                   AND ll.level_decision_mode = 'self' AND ll.adaptation_decision_mode = 'self'
                                   AND ll.queue_decision_mode = 'self' AND m.left_at IS NULL
                                   AND m.joined_at = ll.started_at
                                """, Integer.class, link, id, users.idOf("anna"), users.idOf("boris")))
                .isEqualTo(1);

        users.send(post(MEMBERSHIPS), anna, Map.of("code", code, "displayName", "Anna B"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.learningLinkId").value(link));
        users.send(get("/api/v1/users/me"), anna, null)
                .andExpect(jsonPath("$.displayName").value("Anna B"));
        assertThat(linksOf("anna")).isEqualTo(1);
        assertThat(membershipsOf("anna")).isEqualTo(1);
    }

    @Test
    void aTeacherWhoJoinsAGroupOfAnotherTeacherBeginsToLearnInEverySession() throws Exception {
        Cookie carl = users.onlyTeacher("carl");
        Cookie carlOnAnotherDevice = users.signIn("carl");
        users.send(get("/api/v1/users/me"), carl, null).andExpect(jsonPath("$.roles", contains("teacher")));
        String code = codeOf(create(boris, "Tuesday evening"));

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            users.send(post(MEMBERSHIPS), carl, Map.of("code", code, "displayName", "Carl"))
                    .andExpect(status().isCreated());

            assertThat(log.lines()).containsExactly("INFO learning-start: user " + users.idOf("carl"));
        }
        assertThat(learns("carl")).isTrue();
        users.send(get("/api/v1/users/me"), carl, null).andExpect(jsonPath("$.roles", contains("teacher", "learner")));
        users.send(get("/api/v1/users/me"), carlOnAnotherDevice, null)
                .andExpect(jsonPath("$.roles", contains("teacher", "learner")));
    }

    @Test
    void aNameOfANoBreakSpaceIsRefusedAndNothingIsKept() throws Exception {
        Cookie carl = users.onlyTeacher("carl");
        String code = codeOf(create(boris, "Tuesday evening"));

        users.send(post(MEMBERSHIPS), carl, Map.of("code", code, "displayName", "\u00A0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("displayName"))
                .andExpect(jsonPath("$.errors[0].code").value("not-blank"));

        assertThat(learns("carl")).isFalse();
        assertThat(nameOf("carl")).isNull();
        assertThat(linksOf("carl")).isZero();
        assertThat(membershipsOf("carl")).isZero();
    }

    @Test
    void aRefusedJoiningKeepsNeitherTheRoleNorTheName() throws Exception {
        Cookie carl = users.onlyTeacher("carl");
        JsonNode group = create(boris, "Tuesday evening");
        users.send(delete(GROUPS + "/" + group.path("id").asText() + "/invitations/current"), boris, null)
                .andExpect(status().isNoContent());

        users.send(post(MEMBERSHIPS), carl, Map.of("code", codeOf(group), "displayName", "Carl"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invitation.revoked"));

        assertThat(learns("carl")).isFalse();
        assertThat(nameOf("carl")).isNull();
        assertThat(linksOf("carl")).isZero();
        users.send(get("/api/v1/users/me"), carl, null).andExpect(jsonPath("$.roles", contains("teacher")));
    }

    @Test
    void theRefusalsHaveTheirNamesAndTheFourthCodeInARowWaitsForAPause() throws Exception {
        String code = codeOf(create(boris, "Tuesday evening"));
        users.send(post(MEMBERSHIPS), boris, Map.of("code", code))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invitation.own-group"));
        asOwner().update("UPDATE core.invitation SET valid_until = now() - interval '1 second' WHERE code = ?", code);

        users.send(post(PREVIEWS), anna, Map.of("code", code))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invitation.expired"));
        users.send(post(PREVIEWS), anna, Map.of("code", "NNNNNNNN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("code"))
                .andExpect(jsonPath("$.errors[0].code").value("unknown"));
        users.send(post(MEMBERSHIPS), anna, Map.of("code", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("not-blank"));
        users.send(post(PREVIEWS), anna, Map.of("code", code))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("auth.too-many-attempts"))
                .andExpect(header().exists("Retry-After"));

        assertThat(linksOf("anna")).isZero();
        assertThat(linksOf("boris")).isZero();
    }

    @Test
    void ofTwoLinksThatHaveEndedTheOneThatEndedLastGoesOnAndItsTimeAwayIsABreak() throws Exception {
        String code = codeOf(create(boris, "Tuesday evening"));
        Long idOfAnna = users.idOf("anna");
        asOwner().update("""
                        INSERT INTO core.learning_link (link_kind, learner_user_id, teacher_user_id, started_at,
                                                        ended_at, study_language_id, level_decision_mode,
                                                        adaptation_decision_mode, queue_decision_mode, public_code)
                        SELECT 'with_teacher', ?, ?, started, ended, (SELECT id FROM core.language WHERE code = 'en'),
                               'self', 'self', 'self', public_code
                          FROM (VALUES (TIMESTAMPTZ '2026-01-10 10:00Z', TIMESTAMPTZ '2026-03-10 10:00Z', 'JXQ2345678'),
                                       (TIMESTAMPTZ '2026-05-10 10:00Z', TIMESTAMPTZ '2026-11-10 10:00Z', 'JXQ2345679'))
                               AS earlier (started, ended, public_code)
                        """, idOfAnna, users.idOf("boris"));

        users.send(post(MEMBERSHIPS), anna, Map.of("code", code, "displayName", "Anna"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.learningLinkId").value("JXQ2345679"));

        assertThat(asOwner().queryForList("""
                                SELECT public_code || ' '
                                       || coalesce(to_char(ended_at AT TIME ZONE 'UTC', 'YYYY-MM-DD HH24:MI'), 'goes on')
                                  FROM core.learning_link WHERE learner_user_id = ? ORDER BY public_code
                                """, String.class, idOfAnna))
                .containsExactly("JXQ2345678 2026-03-10 10:00", "JXQ2345679 goes on");
        assertThat(asOwner().queryForObject("""
                                SELECT ll.public_code || ' from ' || to_char(b.started_at AT TIME ZONE 'UTC', 'YYYY-MM-DD HH24:MI')
                                       || ' to the joining: ' || (b.ended_at = m.joined_at)
                                  FROM core.learning_link_break b
                                  JOIN core.learning_link ll ON ll.id = b.learning_link_id
                                  JOIN core.group_membership m ON m.learning_link_id = ll.id
                                 WHERE ll.learner_user_id = ?
                                """, String.class, idOfAnna))
                .isEqualTo("JXQ2345679 from 2026-11-10 10:00 to the joining: true");
    }

    @Test
    void aJoiningWaitsForARevocationThatHoldsTheGroupAndIsThenRefused() throws Exception {
        JsonNode group = create(boris, "Tuesday evening");
        String id = group.path("id").asText();
        Long idOfBoris = users.idOf("boris");
        Future<?> revocation = locks.holdTheRowAfter(() -> teacherGroups.revokeInvitation(idOfBoris, id));

        Future<ResultActions> joining = locks.meanwhile(
                () -> users.send(post(MEMBERSHIPS), anna, Map.of("code", codeOf(group), "displayName", "Anna")));

        // The joining stands at the locked group: it has not read the invitation yet.
        locks.waitUntilWaiting(1);
        assertThat(joining).isNotDone();
        locks.letTheFirstFinish();
        revocation.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        joining.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invitation.revoked"));
        assertThat(linksOf("anna")).isZero();
    }

    @Test
    void twoJoiningsOfOneUserAtOnceGoOneAfterTheOtherAndShareOneLink() throws Exception {
        String first = codeOf(create(boris, "Tuesday evening"));
        String second = codeOf(create(boris, "Thursday morning"));
        Long idOfAnna = users.idOf("anna");
        Future<?> holder = locks.holdTheRowAfter(() -> appUserRepository.lockById(idOfAnna));

        Future<ResultActions> toTheFirst = locks.meanwhile(
                () -> users.send(post(MEMBERSHIPS), anna, Map.of("code", first, "displayName", "Anna")));
        Future<ResultActions> toTheSecond = locks.meanwhile(
                () -> users.send(post(MEMBERSHIPS), anna, Map.of("code", second, "displayName", "Anna")));

        // Both stand at the locked account: neither has looked for a link yet.
        locks.waitUntilWaiting(2);
        assertThat(toTheFirst).isNotDone();
        assertThat(toTheSecond).isNotDone();
        locks.letTheFirstFinish();
        holder.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        toTheFirst.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS).andExpect(status().isCreated());
        toTheSecond.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS).andExpect(status().isCreated());
        assertThat(linksOf("anna")).isEqualTo(1);
        assertThat(membershipsOf("anna")).isEqualTo(2);
    }

    @Test
    void twoJoiningsOfOneUserByOneCodeAtOnceGiveOneMembershipAndOneLink() throws Exception {
        String code = codeOf(create(boris, "Tuesday evening"));
        Long idOfAnna = users.idOf("anna");
        Future<?> holder = locks.holdTheRowAfter(() -> appUserRepository.lockById(idOfAnna));

        Future<ResultActions> first =
                locks.meanwhile(() -> users.send(post(MEMBERSHIPS), anna, Map.of("code", code, "displayName", "Anna")));
        Future<ResultActions> second =
                locks.meanwhile(() -> users.send(post(MEMBERSHIPS), anna, Map.of("code", code, "displayName", "Anna")));

        // Both stand at the locked account: neither has looked for a membership yet.
        locks.waitUntilWaiting(2);
        assertThat(first).isNotDone();
        assertThat(second).isNotDone();
        locks.letTheFirstFinish();
        holder.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        MvcResult one =
                first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS).andReturn();
        MvcResult other =
                second.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS).andReturn();
        assertThat(List.of(one.getResponse().getStatus(), other.getResponse().getStatus()))
                .containsExactlyInAnyOrder(201, 200);
        assertThat(json(one).path("learningLinkId").asText())
                .isEqualTo(json(other).path("learningLinkId").asText());
        assertThat(linksOf("anna")).isEqualTo(1);
        assertThat(membershipsOf("anna")).isEqualTo(1);
    }

    private JsonNode create(Cookie teacher, String name) throws Exception {
        return json(
                users.send(post(GROUPS), teacher, Map.of("name", name, "studyLanguage", "en", "displayName", "Boris"))
                        .andExpect(status().isCreated())
                        .andReturn());
    }

    private static String codeOf(JsonNode group) {
        return group.path("invitation").path("code").asText();
    }

    private static JsonNode json(MvcResult answer) throws Exception {
        return JSON.readTree(answer.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static List<String> fieldsOf(JsonNode node) {
        return node.properties().stream().map(Map.Entry::getKey).toList();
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
                                + " JOIN core.learning_link ll ON ll.id = m.learning_link_id WHERE ll.learner_user_id = ?",
                        Integer.class,
                        users.idOf(user));
    }
}
