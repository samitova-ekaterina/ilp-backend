package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.util.ReflectionTestUtils;

class LearningTest {

    private static final String EMAIL = "anna@example.com";

    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private final TestRegistration registration = new TestRegistration();

    private final Learning learning = registration.learning(new TestClock(TestRegistration.NOW));

    private final AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    private final RequestSession sessionOfTheRequest = registration.signedIn(ANNA);

    @BeforeEach
    void annaRegisteredAsATeacher() {
        ReflectionTestUtils.setField(anna, "registrationRole", RegistrationRole.TEACHER);
        ReflectionTestUtils.setField(anna, "teaches", true);
        ReflectionTestUtils.setField(anna, "learns", false);
    }

    @Test
    void aTeacherBeginsToLearnAndHasBothRolesFromNowOn() {
        assertThat(learning.begin(ANNA, sessionOfTheRequest))
                .contains(new SignedInUser(ANNA, EMAIL, Set.of(Role.TEACHER, Role.LEARNER)));
        assertThat(anna.isLearns()).isTrue();
        assertThat(anna.isTeaches()).isTrue();
    }

    @Test
    void aPersonWhoLearnsAlreadyIsNoNewLearner() {
        ReflectionTestUtils.setField(anna, "learns", true);

        assertThat(learning.begin(ANNA, sessionOfTheRequest)).isEmpty();
        assertThat(anna.isLearns()).isTrue();
    }

    @Test
    void theBeginningTouchesNoSessionAndWritesNothingToTheLog() {
        String onAnotherDevice = registration.sessions.sessionOf(ANNA);

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            learning.begin(ANNA, sessionOfTheRequest);

            assertThat(rememberedBy(onAnotherDevice)).isNull();
            assertThat(log.lines()).isEmpty();
        }
    }

    @Test
    void theAnnouncementWritesTheEventAndTheOtherDevicesOfThePersonGetTheRole() {
        String onAnotherDevice = registration.sessions.sessionOf(ANNA);
        String ofSomeoneElse = registration.sessions.sessionOf(TestRegistration.ID_OF_ANOTHER_ACCOUNT);
        SignedInUser learner = learning.begin(ANNA, sessionOfTheRequest).orElseThrow();

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            learning.announce(learner, sessionOfTheRequest);

            assertThat(log.lines()).containsExactly("INFO learning-start: user " + ANNA);
            assertThat(log.fieldsOf(0))
                    .containsExactly("event.action=learning-start", "event.outcome=success", "user.id=" + ANNA);
            assertThat(log.everything()).doesNotContain(EMAIL);
        }
        assertThat(rememberedBy(onAnotherDevice).getAuthentication().getPrincipal())
                .isEqualTo(learner);
        assertThat(rememberedBy(ofSomeoneElse)).isNull();
        assertThat(rememberedBy(sessionOfTheRequest.id())).isNull();
    }

    @Test
    void aSessionLetInByThePasswordBeforeItWasChangedOnAnotherDeviceBeginsNothing() {
        anna.changePasswordHash("hashed:the password set on another device");

        assertRefused(() -> learning.begin(ANNA, sessionOfTheRequest), ErrorCode.UNAUTHENTICATED);

        assertThat(anna.isLearns()).isFalse();
    }

    @Test
    void theSwitchBeginsTheRoleWritesTheEventAndTheOtherDevicesGetTheRole() {
        String onAnotherDevice = registration.sessions.sessionOf(ANNA);

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            SignedInUser learner = learning.start(ANNA, sessionOfTheRequest).orElseThrow();

            assertThat(learner).isEqualTo(new SignedInUser(ANNA, EMAIL, Set.of(Role.TEACHER, Role.LEARNER)));
            assertThat(anna.isLearns()).isTrue();
            assertThat(log.lines()).containsExactly("INFO learning-start: user " + ANNA);
            assertThat(rememberedBy(onAnotherDevice).getAuthentication().getPrincipal())
                    .isEqualTo(learner);
        }
    }

    @Test
    void theSwitchOfAPersonWhoLearnsAlreadyChangesNothingAndWritesNothing() {
        ReflectionTestUtils.setField(anna, "learns", true);
        String onAnotherDevice = registration.sessions.sessionOf(ANNA);

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            assertThat(learning.start(ANNA, sessionOfTheRequest)).isEmpty();

            assertThat(log.lines()).isEmpty();
            assertThat(rememberedBy(onAnotherDevice)).isNull();
        }
    }

    @Test
    void theSwitchFromASessionLetInByThePasswordBeforeItWasChangedIsRefused() {
        anna.changePasswordHash("hashed:the password set on another device");

        try (CapturedLog log = CapturedLog.of(Learning.class)) {
            assertRefused(() -> learning.start(ANNA, sessionOfTheRequest), ErrorCode.UNAUTHENTICATED);

            assertThat(log.lines()).isEmpty();
        }
        assertThat(anna.isLearns()).isFalse();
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
