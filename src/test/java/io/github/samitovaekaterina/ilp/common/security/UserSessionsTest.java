package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

class UserSessionsTest {

    private static final long ANNA = 7;
    private static final long BORIS = 8;

    private final TestSessions store = new TestSessions();

    private final UserSessions userSessions = new UserSessions(store);

    @Test
    void everySessionOfThePersonIsClosedAndTheSessionsOfOthersStay() {
        store.sessionOf(ANNA);
        String ofBoris = store.sessionOf(BORIS);
        store.sessionOf(ANNA);

        userSessions.closeAll(ANNA);

        assertThat(store.open()).containsExactly(ofBoris);
    }

    @Test
    void closingTheSessionsOfAPersonWhoHasNoneChangesNothing() {
        String ofBoris = store.sessionOf(BORIS);

        userSessions.closeAll(ANNA);

        assertThat(store.open()).containsExactly(ofBoris);
    }

    @Test
    void theSessionsOnOtherDevicesAreClosedAndTheOneOfTheRequestGoesOn() {
        store.sessionOf(ANNA);
        String ofTheRequest = store.sessionOf(ANNA);
        String ofBoris = store.sessionOf(BORIS);
        store.sessionOf(ANNA);

        userSessions.closeOthers(ANNA, ofTheRequest);

        assertThat(store.open()).containsExactly(ofTheRequest, ofBoris);
    }

    @Test
    void aPersonWithOneSessionKeepsItWhenTheOthersAreClosed() {
        String ofTheRequest = store.sessionOf(ANNA);

        userSessions.closeOthers(ANNA, ofTheRequest);

        assertThat(store.open()).containsExactly(ofTheRequest);
    }

    @Test
    void changedDataOfThePersonReachTheSessionsOnTheOtherDevices() {
        String onAnotherDevice = store.sessionOf(ANNA);
        String ofTheRequest = store.sessionOf(ANNA);
        String ofBoris = store.sessionOf(BORIS);
        SignedInUser teacherNow = new SignedInUser(ANNA, "anna@example.com", Set.of(Role.LEARNER, Role.TEACHER));

        userSessions.refreshOthers(teacherNow, ofTheRequest);

        assertThat(rememberedBy(onAnotherDevice).getAuthentication().getPrincipal())
                .isEqualTo(teacherNow);
        assertThat(rememberedBy(onAnotherDevice).getAuthentication().isAuthenticated())
                .isTrue();
        // The session of the request is refreshed by the sign-in of the application, the sessions of others never.
        assertThat(rememberedBy(ofTheRequest)).isNull();
        assertThat(rememberedBy(ofBoris)).isNull();
        assertThat(store.open()).containsExactly(onAnotherDevice, ofTheRequest, ofBoris);
    }

    @Test
    void theSessionsAreFiledUnderTheNumberOfTheUserAndNotUnderTheEmail() {
        SignedInUser anna = new SignedInUser(ANNA, "anna@example.com", Set.of(Role.LEARNER));

        assertThat(anna.getName()).isEqualTo("7").isEqualTo(SignedInUser.nameOf(ANNA));
    }

    private SecurityContext rememberedBy(String sessionId) {
        return store.findById(sessionId).getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
    }
}
