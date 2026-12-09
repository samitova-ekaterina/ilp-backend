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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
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

    @BeforeEach
    void theLocksFindTheAccountsOfAnnaAndBoris() {
        stored.accountsById = id -> id == 1 ? Optional.of(anna) : id == 2 ? Optional.of(boris) : Optional.empty();
    }

    @Test
    void theLinkComesWithTheAccountAsTheLockHasReadItAndNotAsTheCallerHadReadIt() {
        AppUser annaNow = user(1, "anna.corrected@example.com");
        stored.accountsById = id -> id == 1 ? Optional.of(annaNow) : Optional.empty();

        IssuedLink issued = links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);

        assertThat(issued.owner()).isSameAs(annaNow);
        assertThat(stored.rows.get(0).getAppUser()).isSameAs(annaNow);
    }

    @Test
    void theClockIsReadOnlyAfterEveryWaitForALockWhenALinkIsGivenAndWhenItIsUsed() {
        // The locks there were each time the clock was asked: a time read before a wait would be stale.
        List<String> locksAtEachReading = new ArrayList<>();
        clock.onEachReading(() ->
                locksAtEachReading.add("accounts " + stored.lockedUsers.size() + ", links " + stored.lockedLinkReads));

        String value =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();
        links.use(value, LinkPurpose.EMAIL_CONFIRMATION);

        assertThat(locksAtEachReading).containsExactly("accounts 1, links 0", "accounts 2, links 1");
    }

    @Test
    void aLinkToConfirmTheAddressIsNotGivenOnceTheLockedAccountHasItConfirmedAndAPasswordLinkStillIs() {
        // The caller has read the account before the confirmation: the lock reads it as it is now.
        AppUser annaNow = user(1, "anna@example.com");
        annaNow.confirmEmail(START);
        stored.accountsById = id -> Optional.of(annaNow);
        String earlier = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME).value();

        assertRefused(
                () -> links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME), ErrorCode.EMAIL_ALREADY_CONFIRMED);

        assertThat(stored.rows).hasSize(1);
        assertThat(links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME).owner())
                .isSameAs(annaNow);
        assertRefused(() -> links.use(earlier, LinkPurpose.PASSWORD_RESET), ErrorCode.LINK_USED);
    }

    @Test
    void noLinkIsGivenForAnAccountRemovedSinceItWasRead() {
        stored.accountsById = id -> Optional.empty();

        assertRefused(() -> links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME), ErrorCode.UNAUTHENTICATED);
        assertRefused(() -> links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME), ErrorCode.UNAUTHENTICATED);

        assertThat(stored.rows).isEmpty();
    }

    @Test
    void theValueItselfIsNotStoredOnlyItsHash() {
        String value =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();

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
        String first =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();
        String second =
                links.issue(boris, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void aLinkWorksOnceForTheUserItWasSentTo() {
        String value =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();

        assertThat(links.use(value, LinkPurpose.EMAIL_CONFIRMATION)).isSameAs(anna);

        assertRefused(() -> links.use(value, LinkPurpose.EMAIL_CONFIRMATION), ErrorCode.LINK_USED);
    }

    @Test
    void aLinkWorksUntilTheLastMomentOfItsTime() {
        String value =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();
        clock.advance(LIFETIME.minusNanos(1000));

        assertThat(links.use(value, LinkPurpose.EMAIL_CONFIRMATION)).isSameAs(anna);
    }

    @Test
    void aLinkDoesNotWorkFromTheMomentItsTimeHasPassed() {
        String value =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();
        clock.advance(LIFETIME);

        assertRefused(() -> links.use(value, LinkPurpose.EMAIL_CONFIRMATION), ErrorCode.LINK_EXPIRED);
        // A refused link is not used up by the attempt: it stays what it was.
        assertThat(stored.rows.get(0).isUsed()).isFalse();
    }

    @Test
    void aUsedLinkIsNamedUsedAlsoAfterItsTimeHasPassed() {
        String value =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();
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
        String value = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME).value();

        assertThatThrownBy(() -> links.use(value, LinkPurpose.EMAIL_CONFIRMATION))
                .isInstanceOf(InvalidInputException.class);
        assertThat(links.use(value, LinkPurpose.PASSWORD_RESET)).isSameAs(anna);
    }

    @Test
    void aNewLinkClosesTheEarlierLinkOfTheSameUserForTheSamePurpose() {
        String earlier =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();
        String newer =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();

        assertRefused(() -> links.use(earlier, LinkPurpose.EMAIL_CONFIRMATION), ErrorCode.LINK_USED);
        assertThat(links.use(newer, LinkPurpose.EMAIL_CONFIRMATION)).isSameAs(anna);
    }

    @Test
    void aNewLinkLeavesTheLinksForAnotherPurposeAndOfAnotherUserOpen() {
        String forThePassword =
                links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME).value();
        String ofBoris =
                links.issue(boris, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();

        links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME);

        assertThat(links.use(forThePassword, LinkPurpose.PASSWORD_RESET)).isSameAs(anna);
        assertThat(links.use(ofBoris, LinkPurpose.EMAIL_CONFIRMATION)).isSameAs(boris);
    }

    @Test
    void theAccountIsLockedBeforeALinkIsGivenAndBeforeALinkIsUsed() {
        String value =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();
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
        String closed =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();
        String forAnotherPurpose =
                links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME).value();
        String ofAnotherUser =
                links.issue(boris, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();

        links.closeUnused(anna, LinkPurpose.EMAIL_CONFIRMATION);

        assertRefused(() -> links.use(closed, LinkPurpose.EMAIL_CONFIRMATION), ErrorCode.LINK_USED);
        assertThat(links.use(forAnotherPurpose, LinkPurpose.PASSWORD_RESET)).isSameAs(anna);
        assertThat(links.use(ofAnotherUser, LinkPurpose.EMAIL_CONFIRMATION)).isSameAs(boris);
    }

    @Test
    void aLinkIsUsedAndItsUserIsChangedTogether() {
        String value = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME).value();

        AppUser changed = links.use(value, LinkPurpose.PASSWORD_RESET, user -> user.changePasswordHash("a-new-hash"));

        assertThat(changed).isSameAs(anna);
        assertThat(anna.getPasswordHash()).isEqualTo("a-new-hash");
        assertThat(stored.rows.get(0).isUsed()).isTrue();
    }

    @Test
    void aLinkThatIsRefusedChangesNothingInItsUser() {
        String value = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME).value();
        clock.advance(LIFETIME);

        assertRefused(
                () -> links.use(value, LinkPurpose.PASSWORD_RESET, user -> user.changePasswordHash("a-new-hash")),
                ErrorCode.LINK_EXPIRED);

        assertThat(anna.getPasswordHash()).isEqualTo("not-a-hash");
    }

    @Test
    void aLinkThatWouldWorkPassesTheCheckAndIsNotUsedUpByIt() {
        String value = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME).value();

        links.check(value, LinkPurpose.PASSWORD_RESET);
        links.check(value, LinkPurpose.PASSWORD_RESET);

        assertThat(stored.rows.get(0).isUsed()).isFalse();
        assertThat(links.use(value, LinkPurpose.PASSWORD_RESET)).isSameAs(anna);
    }

    @Test
    void theCheckRefusesALinkForTheSameReasonsAsTheUseOfIt() {
        String used = links.issue(anna, LinkPurpose.PASSWORD_RESET, LIFETIME).value();
        links.use(used, LinkPurpose.PASSWORD_RESET);
        String forAnotherPurpose =
                links.issue(anna, LinkPurpose.EMAIL_CONFIRMATION, LIFETIME).value();
        String outOfTime =
                links.issue(boris, LinkPurpose.PASSWORD_RESET, LIFETIME).value();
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
