package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class JavadocRulesTest {

    // The rules are in docs/code-conventions.md; the descriptions are only in the sources, not in the classes.
    private static final JavadocFaults CODE = JavadocFaults.ofFolder(Path.of("src", "main", "java"));

    @Test
    void everyTypeHasADescription() {
        assertThat(CODE.typesWithoutDescription()).isEmpty();
    }

    @Test
    void aTypeOrAFieldIsDescribedInOneSentence() {
        assertThat(CODE.typesAndFieldsWithMoreThanOneSentence()).isEmpty();
    }

    @Test
    void aSentenceHasAtMost20Words() {
        assertThat(CODE.sentencesOver20Words()).isEmpty();
    }

    @Test
    void aMethodOrConstructorDescriptionHasAtMost80Words() {
        assertThat(CODE.methodsOver80Words()).isEmpty();
    }

    @Test
    void noBlockTagIsUsed() {
        assertThat(CODE.blockTags()).isEmpty();
    }

    @Test
    void aMethodOrConstructorDescriptionHasNoColonOrSemicolon() {
        assertThat(CODE.colonsAndSemicolonsInMethods()).isEmpty();
    }

    @Test
    void aMethodOrConstructorDescriptionOpensWithAVerbAndNotWithARefusal() {
        assertThat(CODE.methodsNotOpeningWithAVerb()).isEmpty();
    }

    @Test
    void noWordFromTheListIsUsed() {
        assertThat(CODE.forbiddenWords()).isEmpty();
    }

    @Test
    void noDashIsUsed() {
        assertThat(CODE.dashes()).isEmpty();
    }

    @Test
    void aMethodOfAnAddressHasNoDescription() {
        assertThat(CODE.addressMethodsWithDescriptions()).isEmpty();
    }
}
