package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PasswordRulesTest {

    private static final String NOT_LEAKED = "a quiet walk before breakfast";

    private final List<String> askedOfTheService = new ArrayList<>();

    private boolean theServiceKnowsThePassword;

    private final PasswordRules rules = new PasswordRules(new LeakedPasswordFile(), password -> {
        askedOfTheService.add(password);
        return theServiceKnowsThePassword;
    });

    @Test
    void aPasswordOfFourteenCharactersIsTooShort() {
        assertThat(rules.faultOf("quiet walk 123")).contains(PasswordFault.SIZE);
    }

    @Test
    void aFormIsToldTheFaultWithTheFieldOfTheNewPassword() {
        assertThat(rules.violationOf("quiet walk 123")).contains(new Violation("password", "size"));
        assertThat(rules.violationOf(NOT_LEAKED)).isEmpty();
    }

    @Test
    void aPasswordOfFifteenCharactersIsLongEnough() {
        assertThat(rules.faultOf("quiet walk 1234")).isEmpty();
    }

    @Test
    void aPasswordOfOneHundredAndTwentyEightCharactersIsStillAccepted() {
        assertThat(rules.faultOf("quiet walk ".repeat(11) + "1234567")).isEmpty();
    }

    @Test
    void aPasswordOfOneHundredAndTwentyNineCharactersIsTooLong() {
        assertThat(rules.faultOf("quiet walk ".repeat(11) + "12345678")).contains(PasswordFault.SIZE);
    }

    @Test
    void theLengthIsCountedInCharactersAndNotInTheUnitsOfAJavaString() {
        // One such sign takes two units of a Java string: eight of them are 16 units, fifteen are 30.
        String sign = "\uD83C\uDF3F";

        assertThat(rules.faultOf(sign.repeat(8))).contains(PasswordFault.SIZE);
        assertThat(rules.faultOf(sign.repeat(15))).isEmpty();
    }

    @Test
    void spacesAndLettersOfAnyAlphabetAreAllowedAndNoDigitIsRequired() {
        // A phrase in Russian, written with escapes so that the file stays plain ASCII.
        String phrase = "\u0442\u0438\u0445\u0430\u044f "
                + "\u043f\u0440\u043e\u0433\u0443\u043b\u043a\u0430 \u0434\u043e "
                + "\u0437\u0430\u0432\u0442\u0440\u0430\u043a\u0430";

        assertThat(rules.faultOf(phrase)).isEmpty();
    }

    @Test
    void aPasswordFromTheFileIsRefusedWithoutAskingTheService() {
        assertThat(rules.faultOf("123456789987654321")).contains(PasswordFault.COMPROMISED);
        assertThat(askedOfTheService).isEmpty();
    }

    @Test
    void aPasswordKnownToTheServiceIsRefused() {
        theServiceKnowsThePassword = true;

        assertThat(rules.faultOf(NOT_LEAKED)).contains(PasswordFault.COMPROMISED);
        assertThat(askedOfTheService).containsExactly(NOT_LEAKED);
    }

    @Test
    void aPasswordOfAWrongLengthIsNotSentToTheService() {
        rules.faultOf("short");

        assertThat(askedOfTheService).isEmpty();
    }

    @Test
    void theFrontEndGetsThePermanentNamesOfTheReasons() {
        assertThat(PasswordFault.SIZE.getCode()).isEqualTo("size");
        assertThat(PasswordFault.COMPROMISED.getCode()).isEqualTo("compromised");
    }
}
