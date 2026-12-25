package io.github.samitovaekaterina.ilp.materials.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PdfRectTest {

    private final PdfRect upperLeft = new PdfRect(10, 20, 30, 40);

    private final PdfRect lowerRight = new PdfRect(50, 70, 5, 6);

    @Test
    void aPlaceWithAnotherHoldsBothWhicheverIsNamedFirst() {
        PdfRect both = new PdfRect(10, 20, 45, 56);

        assertThat(upperLeft.with(lowerRight)).isEqualTo(both);
        assertThat(lowerRight.with(upperLeft)).isEqualTo(both);
    }

    @Test
    void aPlaceWithOneInsideItStaysTheSame() {
        PdfRect inside = new PdfRect(15, 25, 1, 1);

        assertThat(upperLeft.with(inside)).isEqualTo(upperLeft);
        assertThat(inside.with(upperLeft)).isEqualTo(upperLeft);
    }

    @Test
    void aPlaceIsTheSameBetweenItsCornersInAnyOrder() {
        assertThat(PdfRect.between(10, 20, 40, 60)).isEqualTo(upperLeft);
        assertThat(PdfRect.between(40, 60, 10, 20)).isEqualTo(upperLeft);
        assertThat(PdfRect.between(10, 60, 40, 20)).isEqualTo(upperLeft);
    }
}
