package io.github.samitovaekaterina.ilp.materials.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PdfDocumentTest {

    @Test
    void theDocumentDoesNotChangeWithTheListsItWasMadeOf() {
        List<PdfWord> words =
                new ArrayList<>(List.of(new PdfWord("one", new PdfRect(0, 0, 1, 1), new PdfFont(false, false, 12))));
        PdfLine line = new PdfLine(words);

        words.clear();

        assertThat(line.words()).hasSize(1);
        assertThatThrownBy(() -> line.words().clear()).isInstanceOf(UnsupportedOperationException.class);
    }
}
