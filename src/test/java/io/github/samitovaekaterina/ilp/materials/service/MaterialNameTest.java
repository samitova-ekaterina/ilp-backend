package io.github.samitovaekaterina.ilp.materials.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MaterialNameTest {

    @ParameterizedTest
    @CsvSource({
        "Unit 5.pdf, Unit 5",
        "Unit 5.PDF, Unit 5",
        "Unit 5, Unit 5",
        "Unit.pdf.pdf, Unit.pdf",
        "Unit.pdf notes, Unit.pdf notes",
        "Unitpdf, Unitpdf",
        "Unit 5.docx, Unit 5.docx",
        "Глагол to be.pdf, Глагол to be",
        "'  Unit 5 .pdf ', Unit 5",
        "C:\\Users\\Anna\\Unit 5.pdf, Unit 5",
        "/home/anna/Unit 5.pdf, Unit 5",
        "C:\\Users/Anna\\Unit 5.pdf, Unit 5"
    })
    void theNameIsTheNameOfTheFileWithoutFoldersAndTheExtension(String fileName, String name) {
        assertThat(MaterialName.of(fileName)).isEqualTo(name);
    }

    @Test
    void controlCharactersAreLeftOut() {
        assertThat(MaterialName.of("Un\u0000it\n \u00075\u009F.pdf")).isEqualTo("Unit 5");
        assertThat(MaterialName.of("Unit 5.p\u0000df\u0001")).isEqualTo("Unit 5");
    }

    @Test
    void aFolderIsLeftOutAlsoWhenItsNameHoldsALineBreak() {
        assertThat(MaterialName.of("my\nfolder/Unit 5.pdf")).isEqualTo("Unit 5");
    }

    @Test
    void aLongNameIsCutToTheLengthOfAName() {
        assertThat(MaterialName.of("a".repeat(101) + ".pdf")).isEqualTo("a".repeat(100));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ".pdf", "   .pdf", "folder/", "\u0000.pdf"})
    void nothingIsLeftOfANameThatHoldsNothingElse(String fileName) {
        assertThat(MaterialName.of(fileName)).isEmpty();
    }
}
