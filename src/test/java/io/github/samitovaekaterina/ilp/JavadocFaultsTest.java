package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class JavadocFaultsTest {

    @Test
    void codeThatKeepsEveryRuleHasNoFault() {
        // A method of an address has no description; a handler of refusals is not an address and may have one.
        JavadocFaults faults = JavadocFaults.ofCode("Box.java", """
                package example;

                /** A box for the personal data of one user. */
                class Box {

                    /** The value the user gave. */
                    private final int value = 1;

                    /** Makes an empty box. */
                    Box() {}

                    /** Returns the value. Refuses a box that was emptied. */
                    int value() {
                        return value;
                    }

                    @GetMapping("/box")
                    int read() {
                        return value();
                    }

                    /** Answers a refusal with its code. */
                    @ExceptionHandler(IllegalStateException.class)
                    int refused() {
                        return 409;
                    }
                }
                """);

        assertThat(faults.all()).isEmpty();
    }

    @Test
    void aTypeWithoutADescriptionIsFoundAlsoWhenNested() {
        JavadocFaults faults = JavadocFaults.ofCode("Box.java", """
                package example;

                /** A box for one value. */
                class Box {

                    record Lid(int size) {}
                }

                class Shelf {}
                """);

        assertThat(faults.typesWithoutDescription()).containsExactly("Box.java:6 Lid", "Box.java:9 Shelf");
    }

    @Test
    void aTypeOrAFieldWithTwoSentencesIsFound() {
        // A method may have more sentences than one.
        JavadocFaults faults = JavadocFaults.ofCode("Box.java", """
                package example;

                /** A box. It holds one value. */
                class Box {

                    /** The value. It never changes. */
                    private final int value = 1;

                    /** Returns the value. Refuses nothing. */
                    int value() {
                        return value;
                    }
                }
                """);

        assertThat(faults.typesAndFieldsWithMoreThanOneSentence())
                .containsExactly("Box.java:4 Box", "Box.java:7 value");
    }

    @Test
    void aSentenceOver20WordsIsFoundAndALinkCountsAsOneWord() {
        // The sentence about the values has 20 words only when its link counts once.
        JavadocFaults faults = JavadocFaults.ofCode("Box.java", """
                package example;

                import java.util.List;

                /**
                 * A box that keeps the values for the time the program runs and gives them back to a caller that asks.
                 */
                class Box {}

                /**
                 * The values in a {@link List}, in the order the user gave them, each kept just as it was given here.
                 */
                record Values(List<Integer> list) {}
                """);

        assertThat(faults.sentencesOver20Words()).containsExactly("Box.java:8 Box (21 words)");
    }

    @Test
    void aMethodDescriptionOver80WordsIsFound() {
        // Five sentences of 17 or 18 words: each is short enough, together they are 89 words.
        JavadocFaults faults = JavadocFaults.ofCode("Box.java", """
                package example;

                /** A box for one value. */
                class Box {

                    /**
                     * Returns the value that the box was made with, also when the box has been moved since.
                     * Refuses a box that was emptied, since an empty box has no value to give back at all.
                     * Writes the reading to the log of events, so that every reading of the box can be found.
                     * Counts the readings of the box in the counter of the box, which grows by one each time.
                     * Answers in whole units, the same units in which the user gave the value to the box first.
                     */
                    int value() {
                        return 1;
                    }
                }
                """);

        assertThat(faults.methodsOver80Words()).containsExactly("Box.java:13 value");
        assertThat(faults.sentencesOver20Words()).isEmpty();
    }

    @Test
    void aBlockTagIsFound() {
        JavadocFaults faults = JavadocFaults.ofCode("Box.java", """
                package example;

                /** A box for one value. */
                class Box {

                    /**
                     * Returns the value.
                     *
                     * @return the value
                     */
                    int value() {
                        return 1;
                    }
                }
                """);

        assertThat(faults.blockTags()).containsExactly("Box.java:11 value");
    }

    @Test
    void aColonOrASemicolonInAMethodDescriptionIsFound() {
        // A type may have a colon in its one sentence.
        JavadocFaults faults = JavadocFaults.ofCode("Box.java", """
                package example;

                /** A box: it holds one value. */
                class Box {

                    /** Returns the value: the one the box was made with. */
                    int value() {
                        return 1;
                    }

                    /** Returns the size; a box holds one value. */
                    int size() {
                        return 1;
                    }
                }
                """);

        assertThat(faults.colonsAndSemicolonsInMethods()).containsExactly("Box.java:7 value", "Box.java:12 size");
    }

    @Test
    void aMethodDescriptionThatDoesNotOpenWithAVerbIsFound() {
        // The summary comes first: a refusal is a sign, said after it.
        JavadocFaults faults = JavadocFaults.ofCode("Box.java", """
                package example;

                /** A box for one value. */
                class Box {

                    /** Makes an empty box. */
                    Box() {}

                    /** Return the value. */
                    int value() {
                        return 1;
                    }

                    /** Refuses an empty box. Returns the size otherwise. */
                    int size() {
                        return 1;
                    }
                }
                """);

        assertThat(faults.methodsNotOpeningWithAVerb()).containsExactly("Box.java:10 value", "Box.java:15 size");
    }

    @Test
    void aWordFromTheListIsFound() {
        // "personal" is another word; "this class" inside a sentence does not speak about the description itself.
        JavadocFaults faults = JavadocFaults.ofCode("Box.java", """
                package example;

                /** A box for the personal data of one user. */
                class Box {

                    /** The value a person gave. */
                    private final int value = 1;

                    /** Returns the value, e.g. a number. */
                    int value() {
                        return value;
                    }

                    /** Saves the box. This method is old. */
                    void save() {}

                    /** Returns the name this class had before. */
                    String formerName() {
                        return "";
                    }
                }
                """);

        assertThat(faults.forbiddenWords())
                .containsExactly("Box.java:7 value", "Box.java:10 value", "Box.java:15 save");
    }

    @Test
    void aDashIsFound() {
        // The dashes are put in by their code points; a hyphen with spaces stands for a dash and is no fault.
        String emDash = Character.toString(0x2014);
        String enDash = Character.toString(0x2013);
        JavadocFaults faults = JavadocFaults.ofCode("Box.java", """
                package example;

                /** A box %s for one value. */
                class Box {

                    /** The value %s one at most. */
                    private final int value = 1;

                    /** Returns the value &mdash; the one given. */
                    int value() {
                        return value;
                    }

                    /** Returns the size - one at most. */
                    int size() {
                        return 1;
                    }
                }
                """.formatted(emDash, enDash));

        assertThat(faults.dashes()).containsExactly("Box.java:4 Box", "Box.java:7 value", "Box.java:10 value");
    }

    @Test
    void aMethodOfAnAddressWithADescriptionIsFound() {
        JavadocFaults faults = JavadocFaults.ofCode("Box.java", """
                package example;

                /** The addresses of a box. */
                @RequestMapping("/api/v1")
                class Box {

                    /** Returns the box. */
                    @GetMapping("/box")
                    int read() {
                        return 1;
                    }

                    /** Answers a refusal with its code. */
                    @ExceptionHandler(IllegalStateException.class)
                    int refused() {
                        return 409;
                    }

                    /** Saves the box. */
                    @PostMapping("/box")
                    void save() {}
                }
                """);

        assertThat(faults.addressMethodsWithDescriptions()).containsExactly("Box.java:8 read", "Box.java:20 save");
    }
}
