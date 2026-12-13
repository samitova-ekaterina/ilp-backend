package io.github.samitovaekaterina.ilp.groups.web;

import static io.github.samitovaekaterina.ilp.groups.TestGroups.FIRST_INVITATION_CODE;
import static io.github.samitovaekaterina.ilp.groups.TestGroups.FIRST_PUBLIC_CODE;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SessionMarks;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.groups.TestGroups;
import io.github.samitovaekaterina.ilp.groups.model.LearningLink;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.service.SessionAccounts;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

class GroupControllerTest {

    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private static final String EMAIL = "anna@example.com";

    private static final Instant NOW = TestRegistration.NOW;

    private final TestGroups groups = new TestGroups();

    private final GroupController controller = new GroupController(
            groups.teacherGroups(), new SessionSignIn(CookieCsrfTokenRepository.withHttpOnlyFalse()));

    private final AppUser anna = groups.registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @BeforeEach
    void theRequestComesWithASessionOfAnna() {
        MockHttpSession session = new MockHttpSession(null, groups.registration.sessions.sessionOf(ANNA));
        SessionMarks.keep(
                session,
                new SessionAccounts(groups.registration.accounts())
                        .current(ANNA)
                        .orElseThrow()
                        .signInMark());
        request.setSession(session);
    }

    @Test
    void aNewGroupIsAnsweredWithItsAddressAndItsFirstInvitation() {
        GroupCreationRequest form = new GroupCreationRequest("Tuesday evening", "en", "Anna Petrova");

        ResponseEntity<GroupResponse> answer = controller.create(form, signedIn(), request);

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(answer.getHeaders().getLocation()).isEqualTo(URI.create("/api/v1/groups/" + FIRST_PUBLIC_CODE));
        assertThat(answer.getBody())
                .isEqualTo(new GroupResponse(
                        FIRST_PUBLIC_CODE,
                        "Tuesday evening",
                        "en",
                        NOW,
                        new InvitationResponse(FIRST_INVITATION_CODE, NOW.plus(Duration.ofDays(14))),
                        List.of()));
        assertThat(anna.getDisplayName()).isEqualTo("Anna Petrova");
    }

    @Test
    void theGroupsOfTheTeacherAreAnsweredAsAList() {
        groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday evening", NOW);

        assertThat(controller.ownGroups(signedIn()))
                .containsExactly(new GroupInListResponse("AAAAAAAAAA", "Tuesday evening", "en", 0));
    }

    @Test
    void aGroupIsAnsweredWithItsInvitationAndWithNoneAfterTheInvitationIsRevoked() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday evening", NOW);
        groups.invitationOf(group, "KKKKKKKK", NOW.plus(Duration.ofDays(1)));

        assertThat(controller.ownGroup("AAAAAAAAAA", signedIn()))
                .isEqualTo(new GroupResponse(
                        "AAAAAAAAAA",
                        "Tuesday evening",
                        "en",
                        NOW,
                        new InvitationResponse("KKKKKKKK", NOW.plus(Duration.ofDays(1))),
                        List.of()));

        controller.revokeInvitation("AAAAAAAAAA", signedIn());

        assertThat(controller.ownGroup("AAAAAAAAAA", signedIn()).invitation()).isNull();
    }

    @Test
    void aGroupIsRenamed() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday evening", NOW);

        controller.rename("AAAAAAAAAA", new GroupNameChangeRequest("Thursday morning"), signedIn());

        assertThat(group.getName()).isEqualTo("Thursday morning");
    }

    @Test
    void aRenewedInvitationIsAnsweredWithTheAddressOfTheCurrentOne() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday evening", NOW);
        groups.invitationOf(group, "KKKKKKKK", NOW.plus(Duration.ofDays(1)));

        ResponseEntity<InvitationResponse> answer = controller.renewInvitation("AAAAAAAAAA", signedIn());

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(answer.getHeaders().getLocation())
                .isEqualTo(URI.create("/api/v1/groups/AAAAAAAAAA/invitations/current"));
        assertThat(answer.getBody())
                .isEqualTo(new InvitationResponse(
                        groups.notRevokedOf(group).getFirst().getCode(), NOW.plus(Duration.ofDays(14))));
    }

    @Test
    void theGroupAndTheListShowTheLearnersInItAndALearnerIsRemoved() {
        StudyGroup group = groups.groupOf(ANNA, "AAAAAAAAAA", "Tuesday evening", NOW);
        groups.registration.anotherAccount("boris@example.com").changeDisplayName("Boris");
        LearningLink ofBoris = groups.linkOf(TestRegistration.ID_OF_ANOTHER_ACCOUNT, ANNA, "EEEEEEEEEE", null);
        groups.membershipOf(ofBoris, group, NOW.minusSeconds(60));

        assertThat(controller.ownGroup("AAAAAAAAAA", signedIn()).members())
                .containsExactly(new MemberResponse("EEEEEEEEEE", "Boris", NOW.minusSeconds(60)));
        assertThat(controller.ownGroups(signedIn()))
                .extracting(GroupInListResponse::memberCount)
                .containsExactly(1L);

        controller.removeMember("AAAAAAAAAA", "EEEEEEEEEE", signedIn());

        assertThat(controller.ownGroup("AAAAAAAAAA", signedIn()).members()).isEmpty();
        assertThat(ofBoris.getEndedAt()).isEqualTo(NOW);
    }

    private static Authentication signedIn() {
        SignedInUser user = new SignedInUser(ANNA, EMAIL, Set.of(Role.LEARNER, Role.TEACHER));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
