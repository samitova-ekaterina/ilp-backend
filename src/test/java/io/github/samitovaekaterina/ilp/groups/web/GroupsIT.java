package io.github.samitovaekaterina.ilp.groups.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestPeople;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.groups.service.CurrentInvitation;
import io.github.samitovaekaterina.ilp.groups.service.StudyGroups;
import io.github.samitovaekaterina.ilp.groups.service.TeacherGroups;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
import org.springframework.transaction.support.TransactionTemplate;

class GroupsIT extends IntegrationTestBase {

    private static final String GROUPS = "/api/v1/groups";

    private static final String SHORT_VALUE = "[2-9A-HJKMNP-Z]{10}";

    private static final String CODE = "[2-9A-HJKMNP-Z]{8}";

    private static final ObjectMapper JSON = new ObjectMapper();

    // Only the border of a test that has gone wrong: a test that works goes on as soon as the database tells it to.
    private static final Duration AT_MOST = Duration.ofSeconds(10);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TeacherGroups teacherGroups;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final ExecutorService threads = Executors.newFixedThreadPool(2);

    private final CountDownLatch theFirstHoldsTheRow = new CountDownLatch(1);

    private final CountDownLatch theFirstMayFinish = new CountDownLatch(1);

    private TestPeople people;

    private Cookie anna;

    @BeforeEach
    void aTeacherIsSignedIn() throws Exception {
        people = new TestPeople(mockMvc, "groups.test");
        anna = people.teacher("anna");
    }

    @AfterEach
    void removeThePeopleWithTheirGroupsAndStopTheThreads() {
        // First of all: a thread left waiting would keep the row locked and the removal below would wait for it.
        theFirstMayFinish.countDown();
        threads.shutdownNow();
        people.removeAll();
    }

    @Test
    void aGroupIsCreatedWithItsFirstInvitationAndAnsweredWithItsShortValueOnly() throws Exception {
        MvcResult created = create(anna, "Tuesday evening", "en", "Anna Petrova")
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode group = json(created);
        String id = group.path("id").asText();
        String code = group.path("invitation").path("code").asText();
        assertThat(id).matches(SHORT_VALUE);
        assertThat(code).matches(CODE);
        assertThat(created.getResponse().getHeader("Location")).isEqualTo(GROUPS + "/" + id);
        // The number of the row stays inside the server: no field of the answer carries it.
        assertThat(fieldsOf(group)).containsExactlyInAnyOrder("id", "name", "studyLanguage", "createdAt", "invitation");
        assertThat(fieldsOf(group.path("invitation"))).containsExactlyInAnyOrder("code", "validUntil");
        assertThat(group.path("name").asText()).isEqualTo("Tuesday evening");
        assertThat(group.path("studyLanguage").asText()).isEqualTo("en");
        assertThat(Instant.parse(group.path("invitation").path("validUntil").asText()))
                .isEqualTo(Instant.parse(group.path("createdAt").asText()).plus(Duration.ofDays(14)));
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT count(*) FROM core.study_group g"
                                        + " JOIN core.invitation i ON i.study_group_id = g.id"
                                        + " WHERE g.public_code = ? AND g.name = 'Tuesday evening' AND i.code = ?"
                                        + " AND i.revoked_at IS NULL"
                                        + " AND i.valid_until = g.created_at + interval '14 days'",
                                Integer.class,
                                id,
                                code))
                .isEqualTo(1);
        assertThat(nameOf("anna")).isEqualTo("Anna Petrova");
    }

    @Test
    void theFirstGroupNeedsTheNameOfTheTeacherAndARefusedFormKeepsNothingOfIt() throws Exception {
        create(anna, "", "xx", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("name", "studyLanguage", "displayName")))
                .andExpect(jsonPath("$.errors[*].code", containsInAnyOrder("not-blank", "unknown", "not-blank")));
        // The name comes with a fault of another field: the whole form is refused, the name with it.
        create(anna, "Tuesday evening", "xx", "Anna Petrova")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("studyLanguage"));

        assertThat(nameOf("anna")).isNull();
        assertThat(groupsOf("anna")).isZero();

        create(anna, "Tuesday evening", "en", "Anna Petrova").andExpect(status().isCreated());
        create(anna, "Thursday morning", "ru", null).andExpect(status().isCreated());

        assertThat(nameOf("anna")).isEqualTo("Anna Petrova");
        assertThat(groupsOf("anna")).isEqualTo(2);
    }

    @Test
    void aTeacherSeesOnlyTheOwnGroupsTheOldestFirst() throws Exception {
        Cookie boris = people.teacher("boris");
        String first = idOf(create(anna, "Tuesday evening", "en", "Anna Petrova"));
        idOf(create(boris, "Of Boris", "en", "Boris"));
        String second = idOf(create(anna, "Thursday morning", "ru", null));

        people.send(get(GROUPS), anna, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(first))
                .andExpect(jsonPath("$[0].name").value("Tuesday evening"))
                .andExpect(jsonPath("$[0].studyLanguage").value("en"))
                .andExpect(jsonPath("$[1].id").value(second))
                .andExpect(jsonPath("$[1].name").value("Thursday morning"))
                .andExpect(jsonPath("$[1].studyLanguage").value("ru"));
    }

    @Test
    void aGroupOfAnotherTeacherIsAnsweredAsOneThatDoesNotExistAndEveryAttemptIsLogged() throws Exception {
        Cookie boris = people.teacher("boris");
        JsonNode group = json(create(anna, "Tuesday evening", "en", "Anna Petrova")
                .andExpect(status().isCreated())
                .andReturn());
        String id = group.path("id").asText();
        String code = group.path("invitation").path("code").asText();
        Long idOfBoris = people.idOf("boris");

        try (CapturedLog log = CapturedLog.of(StudyGroups.class)) {
            people.send(get(GROUPS + "/" + id), boris, null)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("common.not-found"));
            people.send(patch(GROUPS + "/" + id), boris, Map.of("name", "Mine now"))
                    .andExpect(status().isNotFound());
            people.send(post(GROUPS + "/" + id + "/invitations"), boris, null).andExpect(status().isNotFound());
            people.send(delete(GROUPS + "/" + id + "/invitations/current"), boris, null)
                    .andExpect(status().isNotFound());

            String line = "WARN group-access refused: auth.forbidden, user " + idOfBoris;
            assertThat(log.lines()).containsExactly(line, line, line, line);
        }
        people.send(get(GROUPS + "/" + id), anna, null)
                .andExpect(jsonPath("$.name").value("Tuesday evening"))
                .andExpect(jsonPath("$.invitation.code").value(code));
    }

    @Test
    void aGroupThatDoesNotExistIsNotFoundAndNothingGetsIntoTheLog() throws Exception {
        try (CapturedLog log = CapturedLog.of(StudyGroups.class)) {
            // The letter O is not in the alphabet of the short values: no group can have this one.
            people.send(get(GROUPS + "/NOGROUP234"), anna, null).andExpect(status().isNotFound());

            assertThat(log.lines()).isEmpty();
        }
    }

    @Test
    void aRenewalRevokesTheEarlierCodeAndTheNewOneWorksForFourteenDaysFromThen() throws Exception {
        JsonNode group = json(create(anna, "Tuesday evening", "en", "Anna Petrova")
                .andExpect(status().isCreated())
                .andReturn());
        String id = group.path("id").asText();
        String earlier = group.path("invitation").path("code").asText();

        MvcResult renewed = people.send(post(GROUPS + "/" + id + "/invitations"), anna, null)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", GROUPS + "/" + id + "/invitations/current"))
                .andReturn();

        String code = json(renewed).path("code").asText();
        assertThat(code).matches(CODE).isNotEqualTo(earlier);
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT n.valid_until = o.revoked_at + interval '14 days'"
                                        + " FROM core.invitation n, core.invitation o WHERE n.code = ? AND o.code = ?",
                                Boolean.class,
                                code,
                                earlier))
                .isTrue();
        assertThat(notRevokedOf(id)).containsExactly(code);
        people.send(get(GROUPS + "/" + id), anna, null)
                .andExpect(jsonPath("$.invitation.code").value(code));
    }

    @Test
    void twoRenewalsAtOnceGoOneAfterTheOtherAndLeaveOneInvitationNotRevoked() throws Exception {
        String id = idOf(create(anna, "Tuesday evening", "en", "Anna Petrova"));
        Long idOfAnna = people.idOf("anna");
        TransactionTemplate oneOperation = new TransactionTemplate(transactionManager);
        // The first renewal stays open after its work: the row of the group stays locked until the test lets it go.
        Future<?> first = threads.submit(() -> oneOperation.executeWithoutResult(operation -> {
            teacherGroups.renewInvitation(idOfAnna, id);
            waitInTheMiddle();
        }));
        assertThat(theFirstHoldsTheRow.await(AT_MOST.toSeconds(), TimeUnit.SECONDS))
                .isTrue();

        Future<CurrentInvitation> second = threads.submit(() -> teacherGroups.renewInvitation(idOfAnna, id));

        // The second renewal stands at the locked row: it has not revoked anything yet.
        waitUntilARequestWaitsForALock();
        assertThat(second).isNotDone();
        theFirstMayFinish.countDown();
        first.get(AT_MOST.toSeconds(), TimeUnit.SECONDS);
        CurrentInvitation last = second.get(AT_MOST.toSeconds(), TimeUnit.SECONDS);
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT count(*) || ' invitations, ' || count(*) FILTER (WHERE i.revoked_at IS NULL)"
                                        + " || ' not revoked' FROM core.invitation i"
                                        + " JOIN core.study_group g ON g.id = i.study_group_id WHERE g.public_code = ?",
                                String.class,
                                id))
                .isEqualTo("3 invitations, 1 not revoked");
        assertThat(notRevokedOf(id)).containsExactly(last.code());
    }

    @Test
    void aRevokedInvitationLeavesTheGroupWithoutOneAndASecondRevocationIsAnsweredTheSame() throws Exception {
        String id = idOf(create(anna, "Tuesday evening", "en", "Anna Petrova"));

        people.send(delete(GROUPS + "/" + id + "/invitations/current"), anna, null)
                .andExpect(status().isNoContent());
        people.send(get(GROUPS + "/" + id), anna, null)
                .andExpect(jsonPath("$.invitation").value(nullValue()));
        people.send(delete(GROUPS + "/" + id + "/invitations/current"), anna, null)
                .andExpect(status().isNoContent());

        assertThat(notRevokedOf(id)).isEmpty();
    }

    @Test
    void aGroupIsRenamedAndAWrongNameIsAnsweredWithTheReasonOfItsField() throws Exception {
        String id = idOf(create(anna, "Tuesday evening", "en", "Anna Petrova"));

        people.send(patch(GROUPS + "/" + id), anna, Map.of("name", "  Thursday morning "))
                .andExpect(status().isNoContent());
        people.send(patch(GROUPS + "/" + id), anna, Map.of("name", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value("not-blank"));

        people.send(get(GROUPS + "/" + id), anna, null)
                .andExpect(jsonPath("$.name").value("Thursday morning"));
    }

    private ResultActions create(Cookie teacher, String name, String studyLanguage, String displayName)
            throws Exception {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("name", name);
        form.put("studyLanguage", studyLanguage);
        if (displayName != null) {
            form.put("displayName", displayName);
        }
        return people.send(post(GROUPS), teacher, form);
    }

    private static String idOf(ResultActions created) throws Exception {
        return json(created.andExpect(status().isCreated()).andReturn())
                .path("id")
                .asText();
    }

    private static JsonNode json(MvcResult answer) throws Exception {
        return JSON.readTree(answer.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static List<String> fieldsOf(JsonNode node) {
        return node.properties().stream().map(Map.Entry::getKey).toList();
    }

    private String nameOf(String person) {
        return asOwner()
                .queryForObject(
                        "SELECT display_name FROM core.app_user WHERE email = ?", String.class, people.emailOf(person));
    }

    private Integer groupsOf(String person) {
        return asOwner()
                .queryForObject(
                        "SELECT count(*) FROM core.study_group g JOIN core.app_user u ON u.id = g.teacher_user_id"
                                + " WHERE u.email = ?",
                        Integer.class,
                        people.emailOf(person));
    }

    private static List<String> notRevokedOf(String id) {
        return asOwner()
                .queryForList(
                        "SELECT i.code FROM core.invitation i JOIN core.study_group g ON g.id = i.study_group_id"
                                + " WHERE g.public_code = ? AND i.revoked_at IS NULL",
                        String.class,
                        id);
    }

    // Tells the test that the row is locked and keeps the operation open until the test lets it finish.
    private void waitInTheMiddle() {
        theFirstHoldsTheRow.countDown();
        try {
            theFirstMayFinish.await(AT_MOST.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // Asks the database until it shows a lock that a request has asked for and not got: that request waits.
    private static void waitUntilARequestWaitsForALock() throws InterruptedException {
        long border = System.nanoTime() + AT_MOST.toNanos();
        while (asOwner().queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class) == 0) {
            if (System.nanoTime() > border) {
                throw new AssertionError("No request waits for the locked row");
            }
            Thread.sleep(10);
        }
    }
}
