package io.github.samitovaekaterina.ilp.common.code;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** The short random values a user types or sees in an address: invitation codes and public codes of rows. */
@Component
public class RandomCodes {

    // Without 0, 1, I, L and O: read aloud or typed from a screen they are taken for one another.
    static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";

    static final int INVITATION_CODE_LENGTH = 8;

    static final int PUBLIC_CODE_LENGTH = 10;

    static final int TRIES = 3;

    private static final Pattern SPACES_AND_HYPHENS = Pattern.compile("[\\s\\p{Z}\\p{Pd}]");

    private static final Pattern INVITATION_CODE =
            Pattern.compile("[" + ALPHABET + "]{" + INVITATION_CODE_LENGTH + "}");

    private static final Pattern PUBLIC_CODE = Pattern.compile("[" + ALPHABET + "]{" + PUBLIC_CODE_LENGTH + "}");

    private final RandomGenerator random;

    public RandomCodes(RandomGenerator random) {
        this.random = random;
    }

    public String invitationCode() {
        return code(INVITATION_CODE_LENGTH);
    }

    public String publicCode() {
        return code(PUBLIC_CODE_LENGTH);
    }

    /**
     * Brings a code typed by a user to the stored form. The stored form has no spaces or hyphens of any kind, and its
     * letters are capital. No value at all gives an empty text.
     */
    public static String normalize(String typed) {
        if (typed == null) {
            return "";
        }
        return SPACES_AND_HYPHENS.matcher(typed).replaceAll("").toUpperCase(Locale.ROOT);
    }

    /** Tells whether a value is an invitation code. Expects the stored form, see {@link #normalize(String)}. */
    public static boolean isInvitationCode(String value) {
        return value != null && INVITATION_CODE.matcher(value).matches();
    }

    /** Tells whether a value from an address can be the public code of a row at all. */
    public static boolean isPublicCode(String value) {
        return value != null && PUBLIC_CODE.matcher(value).matches();
    }

    /**
     * Gives a value that is not taken yet. Asks for values three times at most and throws IllegalStateException after
     * the third taken one.
     */
    public String free(Supplier<String> values, Predicate<String> taken) {
        for (int attempt = 0; attempt < TRIES; attempt++) {
            String value = values.get();
            if (!taken.test(value)) {
                return value;
            }
        }
        throw new IllegalStateException("No free code after " + TRIES + " tries");
    }

    /**
     * Gives several different values that are not taken yet. Asks once for all of them which ones are taken, and then
     * only for the missing ones. Fails after the same number of tries.
     */
    public List<String> free(int count, Supplier<String> values, Function<Set<String>, Collection<String>> taken) {
        Set<String> free = new LinkedHashSet<>();
        for (int attempt = 0; attempt < TRIES && free.size() < count; attempt++) {
            Set<String> asked = new LinkedHashSet<>();
            for (int missing = free.size(); missing < count; missing++) {
                asked.add(values.get());
            }
            asked.removeAll(Set.copyOf(taken.apply(asked)));
            free.addAll(asked);
        }
        if (free.size() < count) {
            throw new IllegalStateException("No free codes after " + TRIES + " tries");
        }
        return List.copyOf(free);
    }

    private String code(int length) {
        StringBuilder code = new StringBuilder(length);
        for (int position = 0; position < length; position++) {
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }
}
