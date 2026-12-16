package io.github.samitovaekaterina.ilp.common.code;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Random;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

class RandomCodesPropertyTest {

    @Property
    void anInvitationCodeIsEightCharactersOfTheAlphabetWhateverTheSourceOfRandomnessGives(@ForAll long seed) {
        String code = codesFrom(seed).invitationCode();

        assertThat(code).matches("[2-9A-HJKMNP-Z]{8}");
        assertThat(RandomCodes.isInvitationCode(code)).isTrue();
    }

    @Property
    void aPublicCodeIsTenCharactersOfTheAlphabetAndIsNotTakenForAnInvitationCode(@ForAll long seed) {
        String code = codesFrom(seed).publicCode();

        assertThat(code).matches("[2-9A-HJKMNP-Z]{10}");
        assertThat(RandomCodes.isInvitationCode(code)).isFalse();
    }

    @Property
    void aCodeTypedInSmallLettersWithAHyphenAndSpacesIsBroughtBackToItself(
            @ForAll long seed, @ForAll @IntRange(min = 0, max = 8) int hyphenAt) {
        String code = codesFrom(seed).invitationCode();
        String typed = " " + code.substring(0, hyphenAt).toLowerCase(Locale.ROOT) + "-"
                + code.substring(hyphenAt).toLowerCase(Locale.ROOT) + " ";

        assertThat(RandomCodes.normalize(typed)).isEqualTo(code);
    }

    // The seed makes a failing case repeatable: jqwik prints it.
    private static RandomCodes codesFrom(long seed) {
        return new RandomCodes(new Random(seed));
    }
}
