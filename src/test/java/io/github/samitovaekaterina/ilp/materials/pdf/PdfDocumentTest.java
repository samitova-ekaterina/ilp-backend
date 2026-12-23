package io.github.samitovaekaterina.ilp.materials.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PdfDocumentTest {

    private static final PdfRect PLACE = new PdfRect(0, 0, 1, 1);

    private static final PdfWord WORD = new PdfWord("one", PLACE, new PdfFont(false, false, 12));

    @Test
    void theDocumentDoesNotChangeWithTheListsItWasMadeOf() {
        List<PdfWord> words = new ArrayList<>(List.of(WORD));
        PdfLine line = new PdfLine(words);
        List<PdfLine> lines = new ArrayList<>(List.of(line));
        List<PdfRect> images = new ArrayList<>(List.of(PLACE));
        List<PdfLink> links = new ArrayList<>(List.of(new PdfLink("https://example.org/", PLACE)));
        List<PdfFilledRectangle> rectangles = new ArrayList<>(List.of(new PdfFilledRectangle(PLACE, null)));
        PdfPage page = new PdfPage(1, 400, 600, lines, images, links, rectangles);
        List<PdfPage> pages = new ArrayList<>(List.of(page));
        PdfDocument document = new PdfDocument(pages);

        List.of(words, lines, images, links, rectangles, pages).forEach(List::clear);

        assertThat(List.of(
                        line.words(),
                        page.lines(),
                        page.images(),
                        page.links(),
                        page.filledRectangles(),
                        document.pages()))
                .allSatisfy(kept -> {
                    assertThat(kept).hasSize(1);
                    assertThatThrownBy(kept::clear).isInstanceOf(UnsupportedOperationException.class);
                });
    }
}
