package io.github.samitovaekaterina.ilp.materials.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// The figures themselves are checked by PaintedPathTest: here is how much work the sweep takes and what it does then.
class PaintSweepTest {

    private static final IntPredicate EVEN_ODD = turns -> turns % 2 != 0;

    private static final Rectangle2D EVERYTHING = new Rectangle2D.Double(-100, -100, 1000, 1000);

    private static final Rectangle2D UP_TO_THE_LAST = new Rectangle2D.Double(-100, -100, 170, 1000);

    // A place drawn twice holds no paint, and a third rectangle beside it does.
    private static final List<PaintSweep.Outline> FIGURES =
            List.of(rectangle(0, 0, 10, 10), rectangle(0, 0, 10, 10), rectangle(50, 0, 20, 20));

    // Four strips with six sides each, and two places: with two figures around the one and one around the other.
    @ParameterizedTest
    @CsvSource({"1000", "27"})
    void whatHoldsNoPaintIsFoundWhileTheWorkIsNotUsedUp(long work) {
        PaintSweep sweep = new PaintSweep(FIGURES, EVEN_ODD, UP_TO_THE_LAST, 0.5, work);

        assertThat(sweep.numbersOfSeen()).containsExactly(2);
        assertThat(sweep.workLeft()).isEqualTo(work - 27);
    }

    @Test
    void whenTheWorkIsUsedUpTheRestIsToldWithoutALook() {
        assertThat(new PaintSweep(FIGURES, EVEN_ODD, UP_TO_THE_LAST, 0.5, 26).numbersOfSeen())
                .containsExactly(0, 1, 2);
    }

    @Test
    void aFigureThatIsNotAskedForIsNotTold() {
        List<PaintSweep.Outline> figures = List.of(
                new PaintSweep.Outline(corners(new double[] {0, 10, 5}, new double[] {0, 0, 10}), false),
                rectangle(20, 0, 10, 10));

        assertThat(new PaintSweep(figures, EVEN_ODD, EVERYTHING, 0.5, 1000).numbersOfSeen())
                .containsExactly(1);
        assertThat(new PaintSweep(figures, EVEN_ODD, EVERYTHING, 0.5, 0).numbersOfSeen())
                .containsExactly(1);
    }

    @Test
    void twoStripsNoWiderThanARoundingAreOneAndItsMiddleIsLookedAt() {
        Rectangle2D seen = new Rectangle2D.Double(0, 0, 1, 10);

        assertThat(new PaintSweep(List.of(rectangle(0.5, 0, 0.5, 10)), EVEN_ODD, seen, 0.5, 1000).numbersOfSeen())
                .isEmpty();
        assertThat(new PaintSweep(List.of(rectangle(0, 0, 0.5, 10)), EVEN_ODD, seen, 0.5, 1000).numbersOfSeen())
                .containsExactly(0);
    }

    // Between two steep lines side by side the way up is long, and the strip is thin all the same.
    @Test
    void theThicknessOfASteepStripIsMeasuredAcrossIt() {
        assertThat(new PaintSweep(List.of(steep(0), steep(0.1)), EVEN_ODD, EVERYTHING, 0.5, 1000).numbersOfSeen())
                .isEmpty();
        assertThat(new PaintSweep(List.of(steep(0), steep(2)), EVEN_ODD, EVERYTHING, 0.5, 1000).numbersOfSeen())
                .containsExactly(0, 1);
    }

    // A place drawn twice shows paint only where a leaning figure lies over its corner, for a third of a unit.
    @Test
    void aSmallPlaceBesideACrossingIsFound() {
        double[] xs = {1009, 1009.322, 1000.44, 1000.118};
        double[] ys = {5008, 5009.974, 5011.424, 5009.45};
        PaintSweep.Outline over = new PaintSweep.Outline(
                corners(new double[] {1011, 1001, 1001}, new double[] {5019, 5019, 5011}), false);
        Rectangle2D seen = new Rectangle2D.Double(-100, 0, 10_000, 10_000);

        assertThat(new PaintSweep(
                                List.of(
                                        new PaintSweep.Outline(corners(xs, ys), true),
                                        new PaintSweep.Outline(corners(xs, ys), true),
                                        over),
                                EVEN_ODD,
                                seen,
                                0.01,
                                1000)
                        .numbersOfSeen())
                .containsExactly(0, 1);
    }

    // Between its corners at 4 and 100 the figure leans through the seen part, which holds only a small piece of it.
    @Test
    void aLeaningFigureIsFoundInALowSeenPart() {
        PaintSweep.Outline leaning =
                new PaintSweep.Outline(corners(new double[] {0, 100, 104, 4}, new double[] {0, 1000, 1000, 0}), true);

        for (double low : new double[] {100, 800}) {
            assertThat(new PaintSweep(List.of(leaning), EVEN_ODD, new Rectangle2D.Double(0, low, 200, 1), 0.01, 1000)
                            .numbersOfSeen())
                    .containsExactly(0);
        }
    }

    @Test
    void theWorkOfLookingForCrossingsIsCounted() {
        // Ten sides are looked through for the wide strip, and once more for each of the four crossings in it. Then two
        // strips are looked along with four figures each. The last strip is no wider than a rounding.
        PaintSweep.Outline bow =
                new PaintSweep.Outline(corners(new double[] {0, 10, 10, 0}, new double[] {4, 6, 4, 6}), false);
        PaintSweep.Outline narrow =
                new PaintSweep.Outline(corners(new double[] {10, 10.5, 10}, new double[] {0, 0, 2}), false);
        PaintSweep.Outline asked = rectangle(0, 20, 10, 10);
        PaintSweep sweep = new PaintSweep(
                List.of(bow, bow, narrow, asked, asked), EVEN_ODD, new Rectangle2D.Double(0, 0, 10.5, 100), 0.5, 1000);

        assertThat(sweep.numbersOfSeen()).isEmpty();
        assertThat(sweep.workLeft()).isEqualTo(1000 - 10 - 4 * 10 - 2 * (10 + 4));
    }

    // All that is left of the place are two corners, one on each side, that meet in the middle.
    @Test
    void paintIsFoundOnBothSidesOfACrossing() {
        PaintSweep.Outline rest = new PaintSweep.Outline(
                corners(new double[] {0, 10, 10, 0, 0, 10, 10, 0}, new double[] {0, 0, 4, 6, 10, 10, 6, 4}), false);

        assertThat(new PaintSweep(List.of(rectangle(0, 0, 10, 10), rest), EVEN_ODD, EVERYTHING, 0.5, 1000)
                        .numbersOfSeen())
                .containsExactly(0);
    }

    private static PaintSweep.Outline steep(double x) {
        return new PaintSweep.Outline(
                corners(new double[] {x, x + 20, x + 30, x + 10}, new double[] {0, 0, 800, 800}), true);
    }

    private static List<Point2D> corners(double[] xs, double[] ys) {
        return IntStream.range(0, xs.length)
                .<Point2D>mapToObj(number -> new Point2D.Double(xs[number], ys[number]))
                .toList();
    }

    private static PaintSweep.Outline rectangle(double x, double y, double width, double height) {
        return new PaintSweep.Outline(
                corners(new double[] {x, x + width, x + width, x}, new double[] {y, y, y + height, y + height}), true);
    }
}
