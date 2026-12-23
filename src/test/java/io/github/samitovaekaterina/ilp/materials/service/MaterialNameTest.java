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

    // A no-break space, a wide one, a narrow no-break one and the one of Chinese texts.
    @ParameterizedTest
    @ValueSource(strings = {"\u00A0", "\u2003", "\u202F", "\u3000", " \u00A0 "})
    void aSpaceOfAnyKindAroundTheNameDoesNotKeepTheExtension(String space) {
        assertThat(MaterialName.of(space + "Unit 5.pdf" + space)).isEqualTo("Unit 5");
        assertThat(MaterialName.of("a".repeat(101) + ".pdf" + space)).isEqualTo("a".repeat(100));
        assertThat(MaterialName.of(".pdf" + space)).isEmpty();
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
