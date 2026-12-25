package io.github.samitovaekaterina.ilp.materials.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// The numbers are halves of a point, and a rounding is one of them: the borders of every rule can be named exactly.
class PaintedPathTest {

    private static final Rectangle2D EVERYTHING = seen(-10_000_000, -10_000_000, 30_000_000, 30_000_000);

    private final PaintedPath path = new PaintedPath(0.5);

    @ParameterizedTest
    @CsvSource({
        // The hole is as large as the whole but for a rounding on each side, so it is the same place drawn twice.
        "1, 1, 98, 98, 0",
        "0, 0, 98, 100, 1",
        // By one more on one side it is a smaller one inside.
        "2, 0, 98, 100, 1",
        "0, 2, 100, 98, 1",
        "3, 0, 97, 100, 1",
        "0, 3, 100, 97, 1",
        "0, 0, 97, 100, 1",
        "0, 0, 100, 97, 1"
    })
    void aHoleLeavesTheWholeUnlessTheyAreOnePlace(double x, double y, double width, double height, int filled) {
        rectangle(0, 0, 100, 100);
        rectangle(x, y, width, height);

        assertThat(filled(EVERYTHING)).hasSize(filled);
    }

    @ParameterizedTest
    @CsvSource({"99, 0, 0", "98, 0, 1", "0, 99, 0", "0, 98, 1", "-99, 0, 0", "-98, 0, 1", "0, -99, 0", "0, -98, 1"})
    void aPartNoWiderThanARoundingIsNotSeen(double x, double y, int filled) {
        rectangle(0, 0, 100, 100);

        assertThat(filled(seen(x, y, 100, 100))).hasSize(filled);
    }

    // Drawn twice in one place, with a gap that both have: they are both told, and neither counts as inside the other.
    @ParameterizedTest
    @CsvSource({"0, 0, 100, 100", "1, 0, 99, 100", "0, 1, 100, 99", "0, 0, 99, 100", "0, 0, 100, 99", "-1, -1, 102, 102"
    })
    void twoRectanglesInOnePlaceAreBothTold(double x, double y, double width, double height) {
        rectangle(0, 0, 100, 100);
        rectangle(x, y, width, height);
        rectangle(80, 20, -60, 60);
        rectangle(80, 20, -60, 60);

        assertThat(path.filledRectangles(Path2D.WIND_NON_ZERO, EVERYTHING, new AffineTransform()))
                .hasSize(2);
    }

    @Test
    void aStripNoWiderThanARoundingIsNoPaint() {
        // The hole is moved by one against the seen part: a strip of one is painted beside it.
        rectangle(0, 0, 100, 100);
        rectangle(20, 20, 60, 60);

        assertThat(filled(seen(19, 19, 62, 62))).isEmpty();
        path.clear();
        rectangle(0, 0, 100, 100);
        rectangle(20, 20, 60, 60);
        assertThat(filled(seen(18, 19, 62, 62))).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"0", "30", "45", "60"})
    void aThinTurnedFrameIsFound(double angle) {
        turnedRectangle(0, 60_000, angle);
        turnedRectangle(3, 59_994, angle);

        List<List<Point2D>> filled = filled(EVERYTHING);

        assertThat(filled).hasSize(1);
        assertThat(filled.getFirst().getFirst()).isEqualTo(point(3_000_000, 5_000_000));
    }

    @Test
    void thePaintIsLookedForInTheTurnedRectangleAndNotInTheFrameAroundIt() {
        // The other rectangle lies in the corner of that frame, outside the turned one.
        turnedRectangle(0, 100, 45);
        turnedRectangle(0, 100, 45);
        rectangle(2_999_930, 5_000_000, 20, 20);

        assertThat(filled(EVERYTHING)).hasSize(1);
    }

    @Test
    void paintBetweenRoundHolesIsFoundInsideTheBorder() {
        // Two triangles take the whole border away and leave a slanting strip of paint across the middle.
        rectangle(0, 0, 160, 160);
        lines(0, 0, 0, 140, 140, 0);
        lines(160, 160, 160, 20, 20, 160);

        assertThat(filled(EVERYTHING)).hasSize(1);
    }

    @Test
    void manyFiguresAreComparedWithEachOther() {
        // A table of five thousand cells in one path, and under it the same place drawn twice.
        rectangle(0, 0, 4000, 4000);
        rectangle(0, 0, 4000, 4000);
        for (int number = 0; number < 5000; number++) {
            rectangle(number % 100 * 10, number / 100 * 10, 5, 5);
        }

        assertThat(filled(seen(-1000, -1000, 9000, 9000))).hasSize(5002);
        // Between the cells nothing is painted.
        assertThat(filled(seen(506, 506, 3, 3))).isEmpty();
    }

    // Nothing is left of the first two; to see it, each figure would be compared with all the others.
    @ParameterizedTest
    @CsvSource({"20000, 30", "5001, 0"})
    void aRectangleIsToldWithoutALookWhenTheMeasureIsUsedUpByTheOthers(int count, double angle) {
        for (int number = 0; number < count; number++) {
            turnedRectangle(number * 4, 2, angle);
        }
        turnedRectangle(-100, 50, angle);
        turnedRectangle(-100, 50, angle);

        assertThat(filled(EVERYTHING)).hasSize(count + 2);
    }

    // The measure is one for all the paths of a page: a page has any number of them.
    @Test
    void theMeasureUsedUpByOnePathIsNotThereForTheNext() {
        for (int number = 0; number < 20_000; number++) {
            turnedRectangle(number * 4, 2, 30);
        }
        filled(EVERYTHING);
        path.clear();
        rectangle(0, 0, 100, 100);
        rectangle(0, 0, 100, 100);

        assertThat(filled(EVERYTHING)).hasSize(2);
    }

    @Test
    void aLineAfterAClosedFigureStartsWhereThatOneBegan() {
        path.close();
        assertThat(path.current()).isNull();
        path.moveTo(10, 10);
        path.lineTo(20, 10);
        path.close();

        assertThat(path.current()).isEqualTo(new Point2D.Double(10, 10));

        // A round line, closed, and a rectangle drawn from its corner on.
        path.curveTo(0, 0, 10, 40, 30, 10);
        path.close();
        path.lineTo(110, 10);
        path.lineTo(110, 110);
        path.lineTo(10, 110);
        assertThat(filled(EVERYTHING))
                .singleElement()
                .satisfies(corners -> assertThat(corners)
                        .containsExactly(
                                new Point2D.Double(10, 10),
                                new Point2D.Double(110, 10),
                                new Point2D.Double(110, 110),
                                new Point2D.Double(10, 110)));
    }

    @Test
    void paintInTheMiddleIsFoundByTheGridBesideAFigureOfLeaningLines() {
        // Takes away everything but a place of 2 by 2, which it goes around through a cut from its own border.
        rectangle(100, 200, 160, 160);
        lines(
                100, 200, 260, 200, 260, 360, 100, 360, 100, 225, 144, 225, 144, 226, 146, 226, 146, 224, 144, 224, 144,
                225, 100, 225);

        assertThat(filled(EVERYTHING)).hasSize(1);
    }

    // The gap is left empty by the filling, and the paint inside it belongs to the smallest rectangle only.
    @Test
    void aGapWithAPaintedFigureInsideItIsToldToo() {
        rectangle(0, 0, 200, 200);
        rectangle(50, 50, 100, 100);
        rectangle(60, 60, 30, 30);

        assertThat(filled(EVERYTHING)).hasSize(3);
        assertThat(filled(seen(100, 100, 40, 40))).isEmpty();
    }

    // Nothing is left of the whole, and a round figure beside it reaches over its border or not.
    @ParameterizedTest
    @CsvSource({
        // The points that bend the curve lie inside, and the curve does not.
        "150, 50, 150, 70, 0",
        "142, 50, 142, 70, 1",
        "50, 150, 70, 150, 0",
        "50, 142, 70, 142, 1"
    })
    void aRoundFigureReachesAsFarAsItsCurve(double x1, double y1, double x2, double y2, int filled) {
        rectangle(0, 0, 160, 160);
        lines(0, 0, 80, 0, 160, 0, 160, 160, 0, 160);
        // Begins and ends at the point 200 across or up.
        path.moveTo((x1 > 100 ? 200 : x1) / 2, (y1 > 100 ? 200 : y1) / 2);
        path.curveTo(x1 / 2, y1 / 2, x2 / 2, y2 / 2, (x2 > 100 ? 200 : x2) / 2, (y2 > 100 ? 200 : y2) / 2);

        assertThat(filled(EVERYTHING)).hasSize(filled);
    }

    @ParameterizedTest
    @CsvSource({"120, 1", "170, 0"})
    void aFigureOfLinesReachesAsFarAsItsFirstPoint(double x, int filled) {
        rectangle(0, 0, 160, 160);
        lines(0, 0, 80, 0, 160, 0, 160, 160, 0, 160);
        lines(x, 50, 200, 50, 200, 70);

        assertThat(filled(EVERYTHING)).hasSize(filled);
    }

    // A corner is off its place by so much, whatever the unit of the turned drawing is.
    @ParameterizedTest
    @CsvSource({"10, 0.4, 1", "10, 0.6, 0", "0.1, 0.4, 1", "0.1, 0.6, 0"})
    void theRoundingOfATurnedDrawingIsCountedOnThePage(double unit, double off, int filled) {
        AffineTransform drawing = AffineTransform.getRotateInstance(Math.toRadians(45));
        List<Point2D> corners = Stream.of(point(0, 0), point(200, 0), point(200, 80 + 2 * off), point(0, 80))
                .map(corner -> drawing.transform(corner, null))
                .toList();
        path.moveTo(corners.getFirst().getX(), corners.getFirst().getY());
        corners.stream().skip(1).forEach(corner -> path.lineTo(corner.getX(), corner.getY()));
        drawing.scale(unit, unit);

        assertThat(path.filledRectangles(Path2D.WIND_NON_ZERO, EVERYTHING, drawing))
                .hasSize(filled);
    }

    // All the paint that is left lies in a small place at the middle of one side, too thin for the grid.
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void paintAtTheMiddleOfOneSideOfATurnedRectangleIsFound(int side) {
        turnedRectangle(0, 60_000, 30);
        double[][] places = {
            {0, 0}, {29_990, 0}, {29_990, 3}, {30_010, 3}, {30_010, 0}, {60_000, 0}, {60_000, 60_000}, {0, 60_000}
        };
        for (int number = 0; number < places.length; number++) {
            // The same figure turned around the middle, side after side.
            double x = places[number][0];
            double y = places[number][1];
            for (int turn = 0; turn < side; turn++) {
                double before = x;
                x = 60_000 - y;
                y = before;
            }
            Point2D point = turned(x, y, 30);
            if (number == 0) {
                path.moveTo(point.getX(), point.getY());
            } else {
                path.lineTo(point.getX(), point.getY());
            }
        }

        assertThat(filled(EVERYTHING)).hasSize(1);
    }

    // The corners of a picture of ten by ten; the seen part begins so far from its corner.
    @ParameterizedTest
    @CsvSource({"9.5, 0, false", "9, 0, true", "0, 9.5, false", "0, 9, true", "9.5, 9.5, false", "20, 0, false"})
    void aPictureIsSeenWhenMoreThanARoundingOfItIs(double x, double y, boolean isSeen) {
        List<Point2D> corners = List.of(
                new Point2D.Double(0, 0),
                new Point2D.Double(10, 0),
                new Point2D.Double(10, 10),
                new Point2D.Double(0, 10));

        assertThat(PaintedPath.isSeen(corners, new Rectangle2D.Double(x, y, 100, 100), 0.5))
                .isEqualTo(isSeen);
    }

    // Nothing is left of the first two. A curve counts as thirty-two lines and its end.
    @ParameterizedTest
    @CsvSource({"11, 0", "12, 2"})
    void aPathOfTooManyLinesIsToldWithoutALook(int lines, int filled) {
        rectangle(0, 0, 100, 100);
        rectangle(0, 0, 100, 100);
        path.moveTo(500, 500);
        for (int curve = 0; curve < 6_060; curve++) {
            path.curveTo(500, 501, 501, 501, 501, 500);
        }
        for (int line = 0; line < lines; line++) {
            path.lineTo(500 + line % 2, 500);
        }

        assertThat(filled(EVERYTHING)).hasSize(filled);
    }

    @Test
    void noMoreThanTwoHundredThousandFiguresAreKept() {
        for (int number = 0; number < 200_000; number++) {
            path.moveTo(number, 0);
        }

        assertThatThrownBy(() -> path.moveTo(0, 0)).isInstanceOf(UnreadablePdfException.class);
        path.clear();
        path.moveTo(0, 0);
        assertThat(path.current()).isEqualTo(new Point2D.Double(0, 0));
    }

    private static Rectangle2D seen(double x, double y, double width, double height) {
        return new Rectangle2D.Double(x / 2, y / 2, width / 2, height / 2);
    }

    private List<List<Point2D>> filled(Rectangle2D seen) {
        return path.filledRectangles(Path2D.WIND_EVEN_ODD, seen, new AffineTransform());
    }

    private void rectangle(double x, double y, double width, double height) {
        path.rectangle(point(x, y), point(x + width, y), point(x + width, y + height), point(x, y + height));
    }

    // Lies as far from the first corner of the whole along both sides, and is turned around it.
    private void turnedRectangle(double from, double size, double angle) {
        double to = from + size;
        path.rectangle(
                turned(from, from, angle), turned(to, from, angle), turned(to, to, angle), turned(from, to, angle));
    }

    private static Point2D turned(double x, double y, double angle) {
        double sine = Math.sin(Math.toRadians(angle));
        double cosine = Math.cos(Math.toRadians(angle));
        return point(3_000_000 + x * cosine - y * sine, 5_000_000 + x * sine + y * cosine);
    }

    private void lines(double... numbers) {
        path.moveTo(numbers[0] / 2, numbers[1] / 2);
        for (int number = 2; number < numbers.length; number += 2) {
            path.lineTo(numbers[number] / 2, numbers[number + 1] / 2);
        }
        path.close();
    }

    private static Point2D point(double x, double y) {
        return new Point2D.Double(x / 2, y / 2);
    }
}
