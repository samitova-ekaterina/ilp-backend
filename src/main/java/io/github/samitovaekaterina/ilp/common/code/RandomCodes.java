package io.github.samitovaekaterina.ilp.common.code;

import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** The short random values a person types or sees in an address: the code of an invitation, the value of a row. */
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

    private final RandomGenerator random;

    public RandomCodes(RandomGenerator random) {
        this.random = random;
    }

    public String invitationCode() {
        return code(INVITATION_CODE_LENGTH);
    }

    /** The value that stands for a row in addresses and answers instead of its number. */
    public String publicCode() {
        return code(PUBLIC_CODE_LENGTH);
    }

    /**
     * A code as a person may have typed it, in the form codes are stored in: without spaces and hyphens of any kind,
     * in capital letters. No value at all gives an empty text.
     */
    public static String normalize(String typed) {
        if (typed == null) {
            return "";
        }
        return SPACES_AND_HYPHENS.matcher(typed).replaceAll("").toUpperCase(Locale.ROOT);
    }

    /** Expects the stored form, see {@link #normalize(String)}. */
    public static boolean isInvitationCode(String value) {
        return value != null && INVITATION_CODE.matcher(value).matches();
    }

    /**
     * Asks for a value until one is not taken, three times at most, and throws IllegalStateException after the third
     * taken one.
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

    private String code(int length) {
        StringBuilder code = new StringBuilder(length);
        for (int position = 0; position < length; position++) {
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }
}
