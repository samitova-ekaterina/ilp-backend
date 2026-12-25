package io.github.samitovaekaterina.ilp.materials.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// How the letters are read from a drawing is checked by PdfBoxReaderTextTest: here is how many figures are kept.
class MarkedDrawingTest {

    @ParameterizedTest
    @CsvSource({"199, 199, 1", "200, 200, 1", "201, 200, 5", "250, 200, 201"})
    void whatIsPaintedAfterTheMostFiguresIsOneWithTheLast(int bars, int figures, int widthOfTheLast) {
        MarkedDrawing atOnce = new MarkedDrawing();
        MarkedDrawing oneByOne = new MarkedDrawing();
        for (int bar = 0; bar < bars; bar++) {
            List<Point2D> corners = List.of(new Point2D.Double(4 * bar, 0), new Point2D.Double(4 * bar + 1, 10));
            atOnce.beginAFigure(corners);
            oneByOne.beginAFigure(corners);
            oneByOne.paintThePath(true);
        }
        atOnce.paintThePath(true);

        assertThat(oneByOne.figures()).isEqualTo(atOnce.figures());
        List<Rectangle2D> joined = MarkedDrawing.joined(atOnce.figures());
        assertThat(joined).hasSize(figures);
        assertThat(joined.getLast().getWidth()).isEqualTo(widthOfTheLast);
        assertThat(MarkedDrawing.whole(joined)).isEqualTo(new Rectangle2D.Double(0, 0, 4 * bars - 3, 10));
    }
}
