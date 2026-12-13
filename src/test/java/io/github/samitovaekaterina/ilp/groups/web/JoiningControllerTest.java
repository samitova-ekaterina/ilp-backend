package io.github.samitovaekaterina.ilp.groups.web;

import static io.github.samitovaekaterina.ilp.groups.TestGroups.FIRST_PUBLIC_CODE;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SessionMarks;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.groups.TestGroups;
import io.github.samitovaekaterina.ilp.groups.model.GroupMembership;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.service.SessionAccounts;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.test.util.ReflectionTestUtils;

class JoiningControllerTest {

    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private static final long BORIS = TestRegistration.ID_OF_ANOTHER_ACCOUNT;

    private static final String EMAIL = "anna@example.com";

    private static final Instant NOW = TestRegistration.NOW;

    private final TestGroups groups = new TestGroups();

    private final JoiningController controller = new JoiningController(
            groups.groupJoining(),
            groups.learningLinks(),
            new SessionSignIn(CookieCsrfTokenRepository.withHttpOnlyFalse()));

    private final AppUser anna = groups.registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void theRequestComesWithASessionOfAnnaAndBorisHasAGroup() {
        AppUser boris = groups.registration.anotherAccount("boris@example.com");
        boris.changeDisplayName("Boris");
        anna.changeDisplayName("Anna");
        StudyGroup group = groups.groupOf(BORIS, "BBBBBBBBBB", "Tuesday evening", NOW.minus(Duration.ofDays(30)));
        groups.invitationOf(group, "KKKKKKKK", NOW.plus(Duration.ofDays(3)));
        MockHttpSession session = new MockHttpSession(null, groups.registration.sessions.sessionOf(ANNA));
        SessionMarks.keep(
                session,
                new SessionAccounts(groups.registration.accounts())
                        .current(ANNA)
                        .orElseThrow()
                        .signInMark());
        request.setSession(session);
    }

    @AfterEach
    void forgetTheSignedInUser() {
        // The refresh also tells the current thread who is signed in; the next test must start without it.
        SecurityContextHolder.clearContext();
    }

    @Test
    void anInvitationIsShownWithItsGroupTeacherAndLanguage() {
        InvitationPreviewResponse preview =
                controller.preview(new InvitationPreviewRequest("kkkk kkkk"), signedIn(Role.LEARNER));

        assertThat(preview).isEqualTo(new InvitationPreviewResponse("Tuesday evening", "Boris", "en"));
    }

    @Test
    void aNewMembershipIsAnsweredCreatedWithTheAddressOfTheMembershipInTheGroup() {
        ResponseEntity<MembershipResponse> answer =
                controller.join(new MembershipRequest("KKKKKKKK", null), signedIn(Role.LEARNER), request, response);

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(answer.getHeaders().getLocation()).isEqualTo(URI.create("/api/v1/groups/BBBBBBBBBB/membership"));
        assertThat(answer.getBody())
                .isEqualTo(new MembershipResponse("BBBBBBBBBB", "Tuesday evening", "Boris", FIRST_PUBLIC_CODE));
    }

    @Test
    void aSecondJoiningIsAnsweredOkWithoutAnAddress() {
        controller.join(new MembershipRequest("KKKKKKKK", null), signedIn(Role.LEARNER), request, response);

        ResponseEntity<MembershipResponse> answer =
                controller.join(new MembershipRequest("KKKKKKKK", null), signedIn(Role.LEARNER), request, response);

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(answer.getHeaders().getLocation()).isNull();
        assertThat(answer.getBody())
                .isEqualTo(new MembershipResponse("BBBBBBBBBB", "Tuesday evening", "Boris", FIRST_PUBLIC_CODE));
    }

    @Test
    void aPersonWhoBeginsToLearnHasTheRoleInTheSessionOfTheRequestAtOnce() {
        ReflectionTestUtils.setField(anna, "teaches", true);
        ReflectionTestUtils.setField(anna, "learns", false);

        controller.join(new MembershipRequest("KKKKKKKK", "Anna P."), signedIn(Role.TEACHER), request, response);

        assertThat(anna.getDisplayName()).isEqualTo("Anna P.");
        assertThat(rememberedByTheSessionOfTheRequest().getAuthentication().getAuthorities())
                .extracting(Object::toString)
                .containsExactly("ROLE_TEACHER", "ROLE_LEARNER");
    }

    @Test
    void aPersonWhoLearnsAlreadyKeepsTheSessionOfTheRequestAsItWas() {
        controller.join(new MembershipRequest("KKKKKKKK", null), signedIn(Role.LEARNER), request, response);

        assertThat(rememberedByTheSessionOfTheRequest()).isNull();
    }

    @Test
    void aPersonLeavesAGroup() {
        controller.join(new MembershipRequest("KKKKKKKK", null), signedIn(Role.LEARNER), request, response);

        controller.leave("BBBBBBBBBB", signedIn(Role.LEARNER));

        assertThat(groups.savedMemberships)
                .singleElement()
                .extracting(GroupMembership::getLeftAt)
                .isEqualTo(NOW);
    }

    @Test
    void theFormsDoNotShowTheCodeWhenTheyArePrinted() {
        assertThat(new InvitationPreviewRequest("KKKKKKKK").toString()).isEqualTo("InvitationPreviewRequest[...]");
        assertThat(new MembershipRequest("KKKKKKKK", "Anna").toString()).isEqualTo("MembershipRequest[...]");
    }

    private SecurityContext rememberedByTheSessionOfTheRequest() {
        return (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
    }

    private static Authentication signedIn(Role role) {
        SignedInUser user = new SignedInUser(ANNA, EMAIL, Set.of(role));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
