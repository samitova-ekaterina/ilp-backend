package io.github.samitovaekaterina.ilp.materials.pdf;

import java.util.List;

/** A PDF as the parsing sees it, without anything of the library that read it. */
public record PdfDocument(List<PdfPage> pages) {

    public PdfDocument {
        pages = List.copyOf(pages);
    }

    public List<Integer> pagesWithoutText() {
        return pages.stream()
                .filter(page -> !page.hasText())
                .map(PdfPage::number)
                .toList();
    }
}
