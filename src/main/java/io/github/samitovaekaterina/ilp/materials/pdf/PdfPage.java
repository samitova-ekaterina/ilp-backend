package io.github.samitovaekaterina.ilp.materials.pdf;

import java.util.List;

/** A page as it is seen: its number from one, its size in points and what stands on it. */
public record PdfPage(
        int number,
        float width,
        float height,
        List<PdfLine> lines,
        List<PdfRect> images,
        List<PdfLink> links,
        List<PdfFilledRectangle> filledRectangles) {

    public PdfPage {
        lines = List.copyOf(lines);
        images = List.copyOf(images);
        links = List.copyOf(links);
        filledRectangles = List.copyOf(filledRectangles);
    }

    public boolean hasText() {
        return lines.stream().anyMatch(line -> !line.words().isEmpty());
    }
}
