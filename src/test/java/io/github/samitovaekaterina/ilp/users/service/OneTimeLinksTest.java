package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.TestLinks;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class OneTimeLinksTest {

    private static final Instant START = Instant.parse("2026-12-07T10:00:00Z");
    private static final Duration LIFETIME = Duration.ofHours(1);

    private final TestClock clock = new TestClock(START);
    private final TestLinks stored = new TestLinks();
    private final OneTimeLinks links = stored.links(clock);
    private final AppUser anna = user(1, "anna@example.com");
    private final AppUser boris = user(2, "boris@example.com");

    @Test
    void theValueItselfIsNotStoredOnlyItsHash() {
        String value = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);

        assertThat(value).matches("[A-Za-z0-9_-]{43}");
        assertThat(stored.rows).hasSize(1);
        assertThat(ReflectionTestUtils.getField(stored.rows.get(0), "tokenHash"))
                .isEqualTo(Sha256.hex(value))
                .isNotEqualTo(value);
    }

    @Test
    void aLinkIsStoredWithTheMomentItWasCreatedAtAndTheMomentItsTimePasses() {
        links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);

        assertThat(ReflectionTestUtils.getField(stored.rows.get(0), "createdAt"))
                .isEqualTo(START);
        assertThat(ReflectionTestUtils.getField(stored.rows.get(0), "expiresAt"))
                .isEqualTo(START.plus(LIFETIME));
    }

    @Test
    void twoLinksNeverCarryTheSameValue() {
        String first = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);
        String second = links.issue(boris, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void aLinkWorksOnceForTheUserItWasSentTo() {
        String value = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);

        assertThat(links.use(value, LinkPurpose.EMAIL_CONFIRMATION)).isSameAs(anna);

        assertRefused(() -> links.use(value, LinkPurpose.EMAIL_CONFIRMATION), ErrorCode.LINK_USED);
    }

    @Test
    void aLinkWorksUntilTheLastMomentOfItsTime() {
        String value = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);
        clock.advance(LIFETIME.minusNanos(1000));

        assertThat(links.use(value, LinkPurpose.EMAIL_CONFIRMATION)).isSameAs(anna);
    }

    @Test
    void aLinkDoesNotWorkFromTheMomentItsTimeHasPassed() {
        String value = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);
        clock.advance(LIFETIME);

        assertRefused(() -> links.use(value, LinkPurpose.EMAIL_CONFIRMATION), ErrorCode.LINK_EXPIRED);
        // A refused link is not used up by the attempt: it stays what it was.
        assertThat(stored.rows.get(0).isUsed()).isFalse();
    }

    @Test
    void aUsedLinkIsNamedUsedAlsoAfterItsTimeHasPassed() {
        String value = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);
        links.use(value, LinkPurpose.EMAIL_CONFIRMATION);
        clock.advance(LIFETIME.plusHours(1));

        assertRefused(() -> links.use(value, LinkPurpose.EMAIL_CONFIRMATION), ErrorCode.LINK_USED);
    }

    @Test
    void aValueThatStandsInNoLinkIsAFaultOfItsField() {
        links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);

        assertThatThrownBy(() -> links.use("not-a-value-from-a-letter", LinkPurpose.EMAIL_CONFIRMATION))
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal ->
                                assertThat(refusal.getViolations()).containsExactly(new Violation("value", "unknown")));
    }

    @Test
    void aLinkForOnePurposeIsUnknownToTheOtherAndStaysUnused() {
        String value = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME);

        assertThatThrownBy(() -> links.use(value, LinkPurpose.EMAIL_CONFIRMATION))
                .isInstanceOf(InvalidInputException.class);
        assertThat(links.use(value, LinkPurpose.PASSWORD_RESET)).isSameAs(anna);
    }

    @Test
    void aNewLinkClosesTheEarlierLinkOfTheSameUserForTheSamePurpose() {
        String earlier = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);
        String newer = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);

        assertRefused(() -> links.use(earlier, LinkPurpose.EMAIL_CONFIRMATION), ErrorCode.LINK_USED);
        assertThat(links.use(newer, LinkPurpose.EMAIL_CONFIRMATION)).isSameAs(anna);
    }

    @Test
    void aNewLinkLeavesTheLinksForAnotherPurposeAndOfAnotherUserOpen() {
        String forThePassword = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME);
        String ofBoris = links.issue(boris, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);

        links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);

        assertThat(links.use(forThePassword, LinkPurpose.PASSWORD_RESET)).isSameAs(anna);
        assertThat(links.use(ofBoris, LinkPurpose.EMAIL_CONFIRMATION)).isSameAs(boris);
    }

    @Test
    void theAccountIsLockedBeforeALinkIsGivenAndBeforeALinkIsUsed() {
        String value = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);
        assertThat(stored.lockedUsers).containsExactly(1L);

        links.use(value, LinkPurpose.EMAIL_CONFIRMATION);
        assertThat(stored.lockedUsers).containsExactly(1L, 1L);

        // A value that stands in no link belongs to no account, so there is nothing to lock.
        assertThatThrownBy(() -> links.use("not-a-value-from-a-letter", LinkPurpose.EMAIL_CONFIRMATION))
                .isInstanceOf(InvalidInputException.class);
        assertThat(stored.lockedUsers).hasSize(2);
    }

    @Test
    void theUnusedLinksOfAUserAreClosedForOnePurposeAndTheOtherLinksStayInForce() {
        String closed = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);
        String forAnotherPurpose = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME);
        String ofAnotherUser = links.issue(boris, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);

        links.closeUnused(anna, LinkPurpose.EMAIL_CONFIRMATION);

        assertRefused(() -> links.use(closed, LinkPurpose.EMAIL_CONFIRMATION), ErrorCode.LINK_USED);
        assertThat(links.use(forAnotherPurpose, LinkPurpose.PASSWORD_RESET)).isSameAs(anna);
        assertThat(links.use(ofAnotherUser, LinkPurpose.EMAIL_CONFIRMATION)).isSameAs(boris);
    }

    @Test
    void aLinkIsUsedAndItsUserIsChangedTogether() {
        String value = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME);

        AppUser changed = links.use(value, LinkPurpose.PASSWORD_RESET, user -> user.changePasswordHash("a-new-hash"));

        assertThat(changed).isSameAs(anna);
        assertThat(anna.getPasswordHash()).isEqualTo("a-new-hash");
        assertThat(stored.rows.get(0).isUsed()).isTrue();
    }

    @Test
    void aLinkThatIsRefusedChangesNothingInItsUser() {
        String value = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME);
        clock.advance(LIFETIME);

        assertRefused(
                () -> links.use(value, LinkPurpose.PASSWORD_RESET, user -> user.changePasswordHash("a-new-hash")),
                ErrorCode.LINK_EXPIRED);

        assertThat(anna.getPasswordHash()).isEqualTo("not-a-hash");
    }

    @Test
    void aLinkThatWouldWorkPassesTheCheckAndIsNotUsedUpByIt() {
        String value = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME);

        links.check(value, LinkPurpose.PASSWORD_RESET);
        links.check(value, LinkPurpose.PASSWORD_RESET);

        assertThat(stored.rows.get(0).isUsed()).isFalse();
        assertThat(links.use(value, LinkPurpose.PASSWORD_RESET)).isSameAs(anna);
    }

    @Test
    void theCheckRefusesALinkForTheSameReasonsAsTheUseOfIt() {
        String used = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME);
        links.use(used, LinkPurpose.PASSWORD_RESET);
        String forAnotherPurpose = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);
        String outOfTime = links.issue(boris, LinkPurpose.PASSWORD_RESET, LIFETIME);
        clock.advance(LIFETIME);

        assertRefused(() -> links.check(used, LinkPurpose.PASSWORD_RESET), ErrorCode.LINK_USED);
        assertRefused(() -> links.check(outOfTime, LinkPurpose.PASSWORD_RESET), ErrorCode.LINK_EXPIRED);
        assertThatThrownBy(() -> links.check(forAnotherPurpose, LinkPurpose.PASSWORD_RESET))
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal ->
                                assertThat(refusal.getViolations()).containsExactly(new Violation("value", "unknown")));
        assertThatThrownBy(() -> links.check("not-a-value-from-a-letter", LinkPurpose.PASSWORD_RESET))
                .isInstanceOf(InvalidInputException.class);
    }

    private static void assertRefused(Runnable action, ErrorCode reason) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(reason));
    }

    private static AppUser user(long id, String email) {
        AppUser user = new AppUser(
                email, "not-a-hash", 1L, AgeGroup.ADULT, RegistrationRole.LEARNER, 1L, START, "Europe/Vilnius", null);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
