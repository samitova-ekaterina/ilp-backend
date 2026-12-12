package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.util.ReflectionTestUtils;

class TeachingTest {

    private static final String EMAIL = "anna@example.com";
    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private final TestRegistration registration = new TestRegistration();

    private final Teaching teaching = registration.teaching();

    private final AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    private final RequestSession sessionOfTheRequest = registration.signedIn(ANNA);

    @Test
    void anAdultLearnerBeginsToTeachAndHasBothRolesFromNowOn() {
        SignedInUser teacher = teaching.start(ANNA, sessionOfTheRequest);

        assertThat(anna.isTeaches()).isTrue();
        assertThat(teacher).isEqualTo(new SignedInUser(ANNA, EMAIL, Set.of(Role.LEARNER, Role.TEACHER)));
    }

    @Test
    void theOtherDevicesOfThePersonGetTheRoleWithoutANewSignIn() {
        String onAnotherDevice = registration.sessions.sessionOf(ANNA);
        String ofSomeoneElse = registration.sessions.sessionOf(TestRegistration.ID_OF_ANOTHER_ACCOUNT);

        SignedInUser teacher = teaching.start(ANNA, sessionOfTheRequest);

        assertThat(rememberedBy(onAnotherDevice).getAuthentication().getPrincipal())
                .isEqualTo(teacher);
        assertThat(rememberedBy(ofSomeoneElse)).isNull();
        assertThat(registration.sessions.open())
                .containsExactly(sessionOfTheRequest.id(), onAnotherDevice, ofSomeoneElse);
    }

    @Test
    void switchingItOnAgainChangesNothing() {
        teaching.start(ANNA, sessionOfTheRequest);

        SignedInUser teacher = teaching.start(ANNA, sessionOfTheRequest);

        assertThat(anna.isTeaches()).isTrue();
        assertThat(teacher.roles()).containsExactlyInAnyOrder(Role.LEARNER, Role.TEACHER);
    }

    @Test
    void whoRegisteredAsATeacherStaysATeacherOnly() {
        ReflectionTestUtils.setField(anna, "registrationRole", RegistrationRole.TEACHER);
        ReflectionTestUtils.setField(anna, "teaches", true);
        ReflectionTestUtils.setField(anna, "learns", false);

        assertThat(teaching.start(ANNA, sessionOfTheRequest).roles()).containsExactly(Role.TEACHER);
    }

    @Test
    void aPersonFromTheGroupOf14To17MayNotTeachAndNoSessionIsTouched() {
        ReflectionTestUtils.setField(anna, "ageGroup", AgeGroup.FROM_14_TO_17);
        String onAnotherDevice = registration.sessions.sessionOf(ANNA);

        assertRefused(() -> teaching.start(ANNA, sessionOfTheRequest), ErrorCode.FORBIDDEN);

        assertThat(anna.isTeaches()).isFalse();
        assertThat(rememberedBy(onAnotherDevice)).isNull();
    }

    @Test
    void aSessionLetInByThePasswordBeforeItWasChangedOnAnotherDeviceSwitchesNothingOnAndTouchesNoSession() {
        String onAnotherDevice = registration.sessions.sessionOf(ANNA);
        anna.changePasswordHash("hashed:the password set on another device");

        assertRefused(() -> teaching.start(ANNA, sessionOfTheRequest), ErrorCode.UNAUTHENTICATED);

        assertThat(anna.isTeaches()).isFalse();
        assertThat(rememberedBy(onAnotherDevice)).isNull();
    }

    @Test
    void aSessionWhoseAccountIsGoneIsNotSignedInAnyMore() {
        long noSuchUser = 999;

        assertRefused(() -> teaching.start(noSuchUser, sessionOfTheRequest), ErrorCode.UNAUTHENTICATED);
    }

    private SecurityContext rememberedBy(String sessionId) {
        return registration
                .sessions
                .findById(sessionId)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
    }

    private static void assertRefused(Runnable action, ErrorCode reason) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(reason));
    }
}
