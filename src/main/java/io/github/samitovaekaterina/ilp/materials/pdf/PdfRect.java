package io.github.samitovaekaterina.ilp.materials.pdf;

/** A place on a page in points, counted from the upper left corner of the page as it is seen. */
public record PdfRect(float left, float top, float width, float height) {

    /** Makes the place between two opposite corners, in any order. */
    static PdfRect between(float x1, float y1, float x2, float y2) {
        return new PdfRect(Math.min(x1, x2), Math.min(y1, y2), Math.abs(x1 - x2), Math.abs(y1 - y2));
    }

    PdfRect with(PdfRect other) {
        float right = Math.max(left + width, other.left + other.width);
        float bottom = Math.max(top + height, other.top + other.height);
        return between(Math.min(left, other.left), Math.min(top, other.top), right, bottom);
    }
}
