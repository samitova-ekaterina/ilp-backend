package io.github.samitovaekaterina.ilp.common.code;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RandomCodesTest {

    private final List<Integer> askedBounds = new ArrayList<>();

    // Gives 0, 1, 2 and so on, so the code is the alphabet from its start.
    private final RandomCodes codes = new RandomCodes(new RandomGenerator() {

        private int next;

        @Override
        public int nextInt(int bound) {
            askedBounds.add(bound);
            return next++ % bound;
        }

        @Override
        public long nextLong() {
            throw new AssertionError("A character of a code is chosen with nextInt(bound)");
        }
    });

    @Test
    void theAlphabetHas31DifferentCharactersAndNoneOfThoseThatAreEasyToConfuse() {
        assertThat(RandomCodes.ALPHABET).hasSize(31).doesNotContainPattern("[01ILO]");
        assertThat(RandomCodes.ALPHABET.chars().distinct().count()).isEqualTo(31);
        assertThat(RandomCodes.ALPHABET).matches("[2-9A-HJKMNP-Z]+");
    }

    @Test
    void anInvitationCodeIsEightCharactersChosenFromTheWholeAlphabet() {
        assertThat(codes.invitationCode()).isEqualTo("23456789");
        assertThat(askedBounds).hasSize(8).containsOnly(31);
    }

    @Test
    void aPublicCodeIsTenCharactersChosenFromTheWholeAlphabet() {
        assertThat(codes.publicCode()).isEqualTo("23456789AB");
        assertThat(askedBounds).hasSize(10).containsOnly(31);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "K7WQM2XR",
                "k7wqm2xr",
                "K7WQ-M2XR",
                "  k7wq-m2xr  ",
                "K7WQ M2XR",
                "K7WQ\u2013M2XR",
                "K7WQ\u2014M2XR",
                "\u00A0K7WQ\u2011M2XR\t\n"
            })
    void aCodeTypedInAnyOfItsFormsIsBroughtToTheStoredForm(String typed) {
        assertThat(RandomCodes.normalize(typed)).isEqualTo("K7WQM2XR");
    }

    @Test
    void noValueAtAllIsBroughtToAnEmptyText() {
        assertThat(RandomCodes.normalize(null)).isEmpty();
    }

    @Test
    void eightCharactersOfTheAlphabetAreAnInvitationCode() {
        assertThat(RandomCodes.isInvitationCode("K7WQM2XR")).isTrue();
        assertThat(RandomCodes.isInvitationCode("23456789")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "K7WQM2X",
                "K7WQM2XRA",
                "K7WQ-M2XR",
                "k7wqm2xr",
                "K7WQM2X0",
                "K7WQM2X1",
                "K7WQM2XI",
                "K7WQM2XL",
                "K7WQM2XO",
                "K7WQM2X\u0416"
            })
    void anythingElseIsNotAnInvitationCode(String value) {
        assertThat(RandomCodes.isInvitationCode(value)).isFalse();
    }

    @Test
    void noValueAtAllIsNotAnInvitationCode() {
        assertThat(RandomCodes.isInvitationCode(null)).isFalse();
    }

    @Test
    void tenCharactersOfTheAlphabetAreAPublicCode() {
        assertThat(RandomCodes.isPublicCode("K7WQM2XR9A")).isTrue();
        assertThat(RandomCodes.isPublicCode("23456789AB")).isTrue();
        assertThat(RandomCodes.isPublicCode(new RandomCodes(new Random(7)).publicCode()))
                .isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "K7WQM2XR9",
                "K7WQM2XR9AB",
                "K7WQM-2XR9",
                " K7WQM2XR9",
                "K7WQM2XR9 ",
                "K7WQM2XR9\n",
                "k7wqm2xr9a",
                "K7WQM2XR90",
                "K7WQM2XR91",
                "K7WQM2XR9I",
                "K7WQM2XR9L",
                "K7WQM2XR9O",
                "K7WQM2XR9\u0416",
                "K7WQM\u00002XR9"
            })
    void anythingElseIsNotAPublicCode(String value) {
        assertThat(RandomCodes.isPublicCode(value)).isFalse();
    }

    @Test
    void noValueAtAllIsNotAPublicCode() {
        assertThat(RandomCodes.isPublicCode(null)).isFalse();
    }

    @Test
    void theFirstValueIsTakenWhenItIsFreeAndNoOtherIsAskedFor() {
        Deque<String> values = new ArrayDeque<>(List.of("FIRST", "SECOND"));

        String free = codes.free(values::removeFirst, value -> false);

        assertThat(free).isEqualTo("FIRST");
        assertThat(values).containsExactly("SECOND");
    }

    @Test
    void whenTheFirstValueIsTakenTheSecondIsGiven() {
        Deque<String> values = new ArrayDeque<>(List.of("FIRST", "SECOND", "THIRD"));

        String free = codes.free(values::removeFirst, Set.of("FIRST")::contains);

        assertThat(free).isEqualTo("SECOND");
        assertThat(values).containsExactly("THIRD");
    }

    @Test
    void whenTwoValuesAreTakenTheThirdIsGiven() {
        Deque<String> values = new ArrayDeque<>(List.of("FIRST", "SECOND", "THIRD"));

        String free = codes.free(values::removeFirst, Set.of("FIRST", "SECOND")::contains);

        assertThat(free).isEqualTo("THIRD");
    }

    @Test
    void afterThreeTakenValuesNoFourthIsAskedForAndTheFailureIsNotHidden() {
        Deque<String> values = new ArrayDeque<>(List.of("FIRST", "SECOND", "THIRD", "FOURTH"));

        assertThatThrownBy(() -> codes.free(values::removeFirst, value -> true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No free code after 3 tries");
        assertThat(values).containsExactly("FOURTH");
    }

    @Test
    void severalFreeValuesAreAskedForAtOnce() {
        Deque<String> values = new ArrayDeque<>(List.of("FIRST", "SECOND", "THIRD"));
        List<Set<String>> questions = new ArrayList<>();

        List<String> free = codes.free(2, values::removeFirst, asked -> {
            questions.add(Set.copyOf(asked));
            return List.of();
        });

        assertThat(free).containsExactly("FIRST", "SECOND");
        assertThat(questions).containsExactly(Set.of("FIRST", "SECOND"));
        assertThat(values).containsExactly("THIRD");
    }

    // A value that has come twice and a taken one are both asked for anew, and the free ones are kept.
    @Test
    void onlyTheMissingValuesAreAskedForAgain() {
        Deque<String> values = new ArrayDeque<>(List.of("FIRST", "FIRST", "TAKEN", "FIRST", "SECOND", "THIRD"));
        List<Set<String>> questions = new ArrayList<>();

        List<String> free = codes.free(3, values::removeFirst, asked -> {
            questions.add(Set.copyOf(asked));
            return asked.contains("TAKEN") ? List.of("TAKEN") : List.of();
        });

        assertThat(free).containsExactly("FIRST", "SECOND", "THIRD");
        assertThat(questions).containsExactly(Set.of("FIRST", "TAKEN"), Set.of("FIRST", "SECOND"), Set.of("THIRD"));
    }

    @Test
    void afterThreeQuestionsTheFailureOfSeveralValuesIsNotHidden() {
        Deque<String> values = new ArrayDeque<>(List.of("FIRST", "SECOND", "THIRD", "FOURTH"));

        assertThatThrownBy(() -> codes.free(1, values::removeFirst, asked -> asked))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No free codes after 3 tries");
        assertThat(values).containsExactly("FOURTH");
        assertThat(codes.free(0, values::removeFirst, asked -> asked)).isEmpty();
    }
}
