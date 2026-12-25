package io.github.samitovaekaterina.ilp.materials.web;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.samitovaekaterina.ilp.AntiForgery;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestLocks;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.materials.StoredTestFiles;
import io.github.samitovaekaterina.ilp.materials.service.MaterialUpload;
import io.github.samitovaekaterina.ilp.materials.service.NewMaterial;
import io.github.samitovaekaterina.ilp.materials.service.UploadedFile;
import io.github.samitovaekaterina.ilp.reference.AddedLanguages;
import io.github.samitovaekaterina.ilp.storage.StorageSettings;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;

class MaterialAudienceIT extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MaterialUpload materialUpload;

    @Autowired
    private StorageSettings storage;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @TempDir
    private Path folder;

    private final AddedLanguages languages = new AddedLanguages(asOwner());

    private TestUsers users;

    private TestLocks locks;

    private byte[] lesson;

    @BeforeEach
    void prepareTheUsersAndALesson() throws IOException {
        users = new TestUsers(mockMvc, "material-audience.test");
        locks = new TestLocks(transactionManager);
        lesson = Files.readAllBytes(pdf(folder, text("Lesson")));
    }

    @AfterEach
    void removeTheUsersWithTheirMaterialsAndFiles() throws IOException {
        locks.close();
        List<String> files = asOwner()
                .queryForList(
                        "SELECT m.file_location FROM core.material m JOIN core.app_user u ON u.id = m.owner_user_id"
                                + " WHERE u.email LIKE '%@material-audience.test'",
                        String.class);
        users.removeAll();
        languages.removeAll();
        stored().deleteByKeys(files);
    }

    @Test
    void theFirstMaterialForOneselfOpensAnOwnCourseAndTheNextOneGoesIntoIt() throws Exception {
        Cookie anna = users.learner("anna");

        upload(anna, "self")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.audience").value("self"));
        upload(anna, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.audience").value("self"));

        Map<String, Object> link = asOwner()
                .queryForMap(
                        "SELECT l.link_kind, l.teacher_user_id, l.level_decision_mode, l.adaptation_decision_mode,"
                                + " l.queue_decision_mode, l.ended_at, g.code, c.name, c.owner_user_id,"
                                + " (SELECT count(*) FROM core.material m WHERE m.course_id = c.id) AS materials"
                                + " FROM core.learning_link l JOIN core.course c ON c.id = l.course_id"
                                + " JOIN core.language g ON g.id = l.study_language_id WHERE l.learner_user_id = ?",
                        users.idOf("anna"));
        assertThat(link)
                .containsEntry("link_kind", "self_directed")
                .containsEntry("teacher_user_id", null)
                .containsEntry("level_decision_mode", "system")
                .containsEntry("adaptation_decision_mode", "system")
                .containsEntry("queue_decision_mode", "system")
                .containsEntry("ended_at", null)
                .containsEntry("code", "en")
                .containsEntry("name", "English")
                .containsEntry("owner_user_id", users.idOf("anna"))
                .containsEntry("materials", 2L);
        assertThat(coursesOf("anna")).isEqualTo(1);
    }

    @Test
    void anOwnCourseInAnotherLanguageAnEndedOneAndALinkWithATeacherAreNotTaken() throws Exception {
        Cookie anna = users.learner("anna");
        Cookie boris = users.teacher("boris");
        languages.openForMaterials("ru");
        upload(anna, "self").andExpect(status().isCreated());
        Long ended = courseOfTheLastMaterialOf("anna");
        // No request ends such a link yet, so the row is changed here.
        asOwner().update("UPDATE core.learning_link SET ended_at = now() WHERE course_id = ?", ended);
        upload(anna, "self", "ru", "B1").andExpect(status().isCreated());
        Long inAnotherLanguage = courseOfTheLastMaterialOf("anna");
        linkWithATeacher(boris, anna);

        upload(anna, "self").andExpect(status().isCreated());
        Long third = courseOfTheLastMaterialOf("anna");
        assertThat(third).isNotNull().isNotIn(ended, inAnotherLanguage);
        // Now the learner has both links in one language, and the one with the teacher has no course.
        upload(anna, "self").andExpect(status().isCreated());
        assertThat(courseOfTheLastMaterialOf("anna")).isEqualTo(third);
        assertThat(coursesOf("anna")).isEqualTo(3);
    }

    @Test
    void aMaterialForOneselfGoesIntoTheCourseOfItsLanguageWhateverItsLevel() throws Exception {
        languages.openForMaterials("ru");
        Cookie anna = users.learner("anna");

        upload(anna, "self", "ru", "A1")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.studyLanguage").value("ru"))
                .andExpect(jsonPath("$.level").value("A1"));
        upload(anna, "self", "en", "C2").andExpect(status().isCreated());
        upload(anna, "self", "ru", "B1").andExpect(status().isCreated());

        assertThat(asOwner()
                        .queryForList(
                                "SELECT concat_ws(' ', g.code, v.name, c.name, lg.code) FROM core.material m"
                                        + " JOIN core.language g ON g.id = m.study_language_id"
                                        + " JOIN core.cefr_level v ON v.id = m.cefr_level_id"
                                        + " JOIN core.course c ON c.id = m.course_id"
                                        + " JOIN core.learning_link l ON l.course_id = c.id"
                                        + " JOIN core.language lg ON lg.id = l.study_language_id"
                                        + " WHERE m.owner_user_id = ? ORDER BY m.id",
                                String.class,
                                users.idOf("anna")))
                .containsExactly("ru A1 Russian ru", "en C2 English en", "ru B1 Russian ru");
        assertThat(coursesOf("anna")).isEqualTo(2);
    }

    private Long courseOfTheLastMaterialOf(String user) {
        return asOwner()
                .queryForObject(
                        "SELECT course_id FROM core.material WHERE owner_user_id = ? ORDER BY id DESC LIMIT 1",
                        Long.class,
                        users.idOf(user));
    }

    private void linkWithATeacher(Cookie teacher, Cookie learner) throws Exception {
        String group = users.send(
                        post("/api/v1/groups"),
                        teacher,
                        Map.of("name", "Evening group", "studyLanguage", "en", "displayName", "Boris"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        users.send(
                        post("/api/v1/memberships"),
                        learner,
                        Map.of("code", JsonPath.<String>read(group, "$.invitation.code"), "displayName", "Anna"))
                .andExpect(status().isCreated());
    }

    @Test
    void aLearnerSeesTheLinkOfTheOwnCourseWithoutATeacherAndGroups() throws Exception {
        Cookie anna = users.learner("anna");
        upload(anna, "self").andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/learning-links").cookie(anna))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"kind": "self_directed", "studyLanguage": "en", "teacherName": null, "groups": []}]
                        """));
    }

    @Test
    void aMaterialForStudentsLiesInNoCourseAndMakesNoLink() throws Exception {
        Cookie boris = users.onlyTeacher("boris");

        upload(boris, "students")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.audience").value("students"));

        assertThat(asOwner()
                        .queryForMap(
                                "SELECT course_id FROM core.material WHERE owner_user_id = ?", users.idOf("boris")))
                .containsEntry("course_id", null);
        assertThat(coursesOf("boris")).isZero();
        assertThat(linksOf("boris")).isZero();
        assertThat(asOwner().queryForMap("SELECT teaches, learns FROM core.app_user WHERE id = ?", users.idOf("boris")))
                .containsEntry("teaches", true)
                .containsEntry("learns", false);
    }

    @Test
    void twoLearnersOfOneLanguageHaveACourseEach() throws Exception {
        Cookie anna = users.learner("anna");
        Cookie vera = users.learner("vera");

        upload(anna, "self").andExpect(status().isCreated());
        upload(vera, "self").andExpect(status().isCreated());
        upload(anna, "self").andExpect(status().isCreated());

        assertThat(materialsInTheOwnCourseOf("anna")).isEqualTo(2);
        assertThat(materialsInTheOwnCourseOf("vera")).isEqualTo(1);
        assertThat(coursesOf("anna")).isEqualTo(1);
        assertThat(coursesOf("vera")).isEqualTo(1);
    }

    private Integer materialsInTheOwnCourseOf(String user) {
        return asOwner()
                .queryForObject(
                        "SELECT count(*) FROM core.material m JOIN core.course c ON c.id = m.course_id"
                                + " WHERE m.owner_user_id = c.owner_user_id AND c.owner_user_id = ?",
                        Integer.class,
                        users.idOf(user));
    }

    @Test
    void aMaterialForStudentsIsRefusedToOneWhoDoesNotTeach() throws Exception {
        assertForbiddenAndNothingIsKept("anna", users.learner("anna"), "students");
    }

    @Test
    void aMaterialForOneselfIsRefusedToOneWhoDoesNotLearnAndTheUploadGivesNoRole() throws Exception {
        Cookie boris = users.onlyTeacher("boris");

        assertForbiddenAndNothingIsKept("boris", boris, "self");
        assertForbiddenAndNothingIsKept("boris", boris, null);
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT learns FROM core.app_user WHERE id = ?", Boolean.class, users.idOf("boris")))
                .isFalse();
    }

    @Test
    void twoFirstUploadsAtOnceAreBothTakenAndShareOneCourse() throws Exception {
        Cookie anna = users.learner("anna");
        SignedInUser signedIn = new SignedInUser(users.idOf("anna"), users.emailOf("anna"), Set.of(Role.LEARNER));
        NewMaterial form = new NewMaterial(
                new UploadedFile("Unit 1.pdf", new ByteArrayResource(lesson)), "B1", "en", "self", true);

        // The first has written its course and has not finished: the second sees no course and begins one of its own.
        Future<?> first = locks.holdTheRowAfter(() -> materialUpload.upload(signedIn, form));
        Future<ResultActions> second = locks.meanwhile(() -> upload(anna, "self"));
        locks.waitUntilWaiting(1);
        locks.letTheFirstFinish();

        first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        second.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS).andExpect(status().isCreated());
        assertThat(coursesOf("anna")).isEqualTo(1);
        assertThat(linksOf("anna")).isEqualTo(1);
        assertThat(asOwner()
                        .queryForList(
                                "SELECT m.course_id = c.id FROM core.material m"
                                        + " JOIN core.course c ON c.owner_user_id = m.owner_user_id"
                                        + " WHERE m.owner_user_id = ?",
                                Boolean.class,
                                users.idOf("anna")))
                .containsExactly(true, true);
    }

    private void assertForbiddenAndNothingIsKept(String user, Cookie session, String audience) throws Exception {
        List<Path> filesBefore = stored().all();

        upload(session, audience)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("auth.forbidden"));

        assertThat(asOwner()
                        .queryForObject(
                                "SELECT count(*) FROM core.material WHERE owner_user_id = ?",
                                Integer.class,
                                users.idOf(user)))
                .isZero();
        assertThat(coursesOf(user)).isZero();
        assertThat(linksOf(user)).isZero();
        assertThat(stored().all()).isEqualTo(filesBefore);
    }

    private Integer coursesOf(String user) {
        return asOwner()
                .queryForObject(
                        "SELECT count(*) FROM core.course WHERE owner_user_id = ?", Integer.class, users.idOf(user));
    }

    private Integer linksOf(String user) {
        return asOwner()
                .queryForObject(
                        "SELECT count(*) FROM core.learning_link WHERE learner_user_id = ?",
                        Integer.class,
                        users.idOf(user));
    }

    private ResultActions upload(Cookie session, String audience) throws Exception {
        return upload(session, audience, "en", "B1");
    }

    private ResultActions upload(Cookie session, String audience, String language, String level) throws Exception {
        MockMultipartHttpServletRequestBuilder form =
                multipart("/api/v1/materials").file(new MockMultipartFile("file", "Unit 5.pdf", null, lesson));
        form.param("level", level).param("studyLanguage", language).param("rightsConfirmed", "true");
        if (audience != null) {
            form.param("audience", audience);
        }
        return mockMvc.perform(form.cookie(session).with(AntiForgery.token()));
    }

    private StoredTestFiles stored() {
        return new StoredTestFiles(storage.disk().folder());
    }
}
