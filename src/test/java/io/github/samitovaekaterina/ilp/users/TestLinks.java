package io.github.samitovaekaterina.ilp.users;

import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import io.github.samitovaekaterina.ilp.users.model.OneTimeLink;
import io.github.samitovaekaterina.ilp.users.repository.AppUserRepository;
import io.github.samitovaekaterina.ilp.users.repository.OneTimeLinkRepository;
import io.github.samitovaekaterina.ilp.users.service.LinkSettings;
import io.github.samitovaekaterina.ilp.users.service.OneTimeLinks;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.test.util.ReflectionTestUtils;

/** The one-time links on a stand-in held in memory: for fast tests, without a database. */
public final class TestLinks {

    public static final String SCREEN_ADDRESS = "https://ilp.test";

    public static final Duration EMAIL_CONFIRMATION_LIFETIME = Duration.ofHours(24);

    public static final Duration PASSWORD_RESET_LIFETIME = Duration.ofHours(1);

    // The value stands after the "#" sign: 32 random bytes written with 43 characters that are safe in an address.
    private static final Pattern VALUE_IN_A_LETTER = Pattern.compile("#([A-Za-z0-9_-]{43})(?![A-Za-z0-9_-])");

    public final List<OneTimeLink> rows = new ArrayList<>();

    /** The numbers of the users whose rows were locked by the operations with links, in the order of the locks. */
    public final List<Long> lockedUsers = new ArrayList<>();

    /** How many times a link was read under its lock: by the use of a link, not by a look at it. */
    public int lockedLinkReads;

    /** Where a lock finds the row of an account; until a test says where, it finds none, as for a removed account. */
    public Function<Long, Optional<AppUser>> accountsById = id -> Optional.empty();

    public OneTimeLinks links(Clock clock) {
        return new OneTimeLinks(new Rows(), new Locks(), clock);
    }

    public static LinkSettings settings() {
        return new LinkSettings(SCREEN_ADDRESS, EMAIL_CONFIRMATION_LIFETIME, PASSWORD_RESET_LIFETIME);
    }

    /** The value a person would send back after opening the link of this letter. */
    public static String valueFrom(Mail letter) {
        Matcher found = VALUE_IN_A_LETTER.matcher(letter.text());
        if (!found.find()) {
            throw new AssertionError("The letter has no link with a value: " + letter.subject());
        }
        return found.group(1);
    }

    private final class Rows implements OneTimeLinkRepository {

        @Override
        public OneTimeLink save(OneTimeLink link) {
            if (rows.stream().noneMatch(row -> row == link)) {
                rows.add(link);
            }
            return link;
        }

        @Override
        public Optional<OneTimeLink> findByTokenHash(String tokenHash) {
            lockedLinkReads++;
            return find(tokenHash);
        }

        @Override
        public Optional<OneTimeLink> readByTokenHash(String tokenHash) {
            return find(tokenHash);
        }

        @Override
        public Optional<Long> findUserIdByTokenHash(String tokenHash) {
            return find(tokenHash).map(row -> row.getAppUser().getId());
        }

        private Optional<OneTimeLink> find(String tokenHash) {
            return rows.stream()
                    .filter(row -> tokenHash.equals(ReflectionTestUtils.getField(row, "tokenHash")))
                    .findFirst();
        }

        @Override
        public int closeUnused(AppUser user, LinkPurpose purpose, Instant moment) {
            int closed = 0;
            for (OneTimeLink row : rows) {
                if (row.getAppUser().equals(user) && row.getPurpose() == purpose && !row.isUsed()) {
                    row.use(moment);
                    closed++;
                }
            }
            return closed;
        }
    }

    // Of the accounts the links need one thing only: the lock of a row. A stand-in has no rows to lock, it remembers.
    private final class Locks implements AppUserRepository {

        @Override
        public AppUser save(AppUser user) {
            throw new UnsupportedOperationException("The links save no account");
        }

        @Override
        public Optional<AppUser> findByEmail(String email) {
            return Optional.empty();
        }

        @Override
        public Optional<AppUser> findById(Long id) {
            return Optional.empty();
        }

        @Override
        public List<AppUser> findByIdIn(Collection<Long> ids) {
            return List.of();
        }

        @Override
        public Optional<AppUser> lockById(Long id) {
            lockedUsers.add(id);
            return accountsById.apply(id);
        }
    }
}
