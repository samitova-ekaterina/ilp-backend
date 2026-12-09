package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import io.github.samitovaekaterina.ilp.users.model.OneTimeLink;
import io.github.samitovaekaterina.ilp.users.repository.AppUserRepository;
import io.github.samitovaekaterina.ilp.users.repository.OneTimeLinkRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The links sent in letters: each works once and for a limited time. Every method is one short operation. An
 * operation locks the account first and a link after it, always in this order, so no two of them wait for each other.
 */
@Service
public class OneTimeLinks {

    /** The field of a request that carries the value from a letter. */
    public static final String VALUE = "value";

    static final String UNKNOWN = "unknown";

    // 256 random bits: such a value cannot be guessed, so the attempts to use a link need no count.
    private static final int VALUE_BYTES = 32;

    private final OneTimeLinkRepository oneTimeLinkRepository;

    private final AppUserRepository appUserRepository;

    private final Clock clock;

    private final SecureRandom random = new SecureRandom();

    public OneTimeLinks(OneTimeLinkRepository oneTimeLinkRepository, AppUserRepository appUserRepository, Clock clock) {
        this.oneTimeLinkRepository = oneTimeLinkRepository;
        this.appUserRepository = appUserRepository;
        this.clock = clock;
    }

    /**
     * A new link of the user; the earlier unused links for the same purpose stop working. Returns the value with the
     * account as it is now: its address may have been corrected since the given object was read. Refused for an
     * account removed since then, and a link to confirm the address once the address is confirmed.
     */
    @Transactional
    public IssuedLink issue(AppUser user, LinkPurpose purpose, Duration lifetime) {
        // Of two requests for a link at once the second waits here and then closes the link of the first.
        // An account removed in the meantime gets no link: the answer is the one to a session whose account is gone.
        AppUser owner = appUserRepository
                .lockById(user.getId())
                .orElseThrow(() -> new RefusalException(ErrorCode.UNAUTHENTICATED));
        // Judged on the locked row, not on the copy of the caller: a confirmation finished a moment ago is seen here.
        if (purpose == LinkPurpose.EMAIL_CONFIRMATION && owner.isEmailConfirmed()) {
            throw new RefusalException(ErrorCode.EMAIL_ALREADY_CONFIRMED);
        }
        // Read after the wait: a link saved by the request that waited less cannot be closed before it was made.
        Instant now = clock.instant();
        oneTimeLinkRepository.closeUnused(owner, purpose, now);
        byte[] bytes = new byte[VALUE_BYTES];
        random.nextBytes(bytes);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        oneTimeLinkRepository.save(new OneTimeLink(owner, purpose, Sha256.hex(value), now, now.plus(lifetime)));
        return new IssuedLink(owner, value);
    }

    /**
     * Uses the link with this value and returns the user it was sent to; refuses a link that was used or replaced,
     * and one whose time has passed; a value that stands in no link for this purpose is a fault of its field.
     */
    @Transactional
    public AppUser use(String value, LinkPurpose purpose) {
        String tokenHash = Sha256.hex(value);
        // The account of the link is locked before the link: a change of the account going on now is finished first.
        oneTimeLinkRepository.findUserIdByTokenHash(tokenHash).ifPresent(appUserRepository::lockById);
        Optional<OneTimeLink> found = oneTimeLinkRepository.findByTokenHash(tokenHash);
        // Read after both waits, for the account and for the link: the time of the link is judged when it is used.
        Instant now = clock.instant();
        OneTimeLink link = working(found, purpose, now);
        link.use(now);
        return link.getAppUser();
    }

    /** Uses the link and changes its user in the same operation: both are done or neither. */
    @Transactional
    public AppUser use(String value, LinkPurpose purpose, Consumer<AppUser> change) {
        AppUser user = use(value, purpose);
        change.accept(user);
        return user;
    }

    /**
     * Closes the unused links of the user for this purpose. Meant for an operation that changes the user and has
     * locked the account already: the links stop working together with that change.
     */
    @Transactional
    public void closeUnused(AppUser user, LinkPurpose purpose) {
        oneTimeLinkRepository.closeUnused(user, purpose, clock.instant());
    }

    /** Refuses a link that would not work now, for the same reasons as the use of it, and changes nothing. */
    @Transactional(readOnly = true)
    public void check(String value, LinkPurpose purpose) {
        working(oneTimeLinkRepository.readByTokenHash(Sha256.hex(value)), purpose, clock.instant());
    }

    private static OneTimeLink working(Optional<OneTimeLink> found, LinkPurpose purpose, Instant now) {
        OneTimeLink link = found.filter(row -> row.getPurpose() == purpose)
                .orElseThrow(() -> new InvalidInputException(List.of(new Violation(VALUE, UNKNOWN))));
        if (link.isUsed()) {
            throw new RefusalException(ErrorCode.LINK_USED);
        }
        if (link.isExpiredAt(now)) {
            throw new RefusalException(ErrorCode.LINK_EXPIRED);
        }
        return link;
    }
}
