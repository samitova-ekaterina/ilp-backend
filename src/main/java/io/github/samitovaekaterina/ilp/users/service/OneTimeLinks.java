package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import io.github.samitovaekaterina.ilp.users.model.OneTimeLink;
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

/** The links sent in letters: each works once and for a limited time. Every method is one short operation. */
@Service
public class OneTimeLinks {

    /** The field of a request that carries the value from a letter. */
    public static final String VALUE = "value";

    static final String UNKNOWN = "unknown";

    // 256 random bits: such a value cannot be guessed, so the attempts to use a link need no count.
    private static final int VALUE_BYTES = 32;

    private final OneTimeLinkRepository oneTimeLinkRepository;

    private final Clock clock;

    private final SecureRandom random = new SecureRandom();

    public OneTimeLinks(OneTimeLinkRepository oneTimeLinkRepository, Clock clock) {
        this.oneTimeLinkRepository = oneTimeLinkRepository;
        this.clock = clock;
    }

    /** A new link of the user; the earlier unused links for the same purpose stop working. Returns the value. */
    @Transactional
    public String issue(AppUser user, LinkPurpose purpose, Duration lifetime) {
        Instant now = clock.instant();
        oneTimeLinkRepository.closeUnused(user, purpose, now);
        byte[] bytes = new byte[VALUE_BYTES];
        random.nextBytes(bytes);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        oneTimeLinkRepository.save(new OneTimeLink(user, purpose, Sha256.hex(value), now, now.plus(lifetime)));
        return value;
    }

    /**
     * Uses the link with this value and returns the user it was sent to; refuses a link that was used or replaced,
     * and one whose time has passed; a value that stands in no link for this purpose is a fault of its field.
     */
    @Transactional
    public AppUser use(String value, LinkPurpose purpose) {
        Instant now = clock.instant();
        OneTimeLink link = working(oneTimeLinkRepository.findByTokenHash(Sha256.hex(value)), purpose, now);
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
