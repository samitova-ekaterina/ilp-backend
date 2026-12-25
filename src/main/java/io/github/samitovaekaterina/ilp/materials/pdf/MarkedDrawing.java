package io.github.samitovaekaterina.ilp.materials.pdf;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Optional;

/** The place that a part of a page takes with its lines and pictures. */
final class MarkedDrawing {

    // The last figure of the path and the figures before it, or null when there are none.
    private Rectangle2D figure;

    private Rectangle2D path;

    private Rectangle2D painted;

    private boolean isPartlyHidden;

    /** Begins a new figure of the path. */
    void beginAFigure(List<Point2D> points) {
        // An order without its numbers draws nothing.
        if (!points.isEmpty()) {
            endTheFigure();
            figure = PaintedPath.boundsOf(points);
        }
    }

    /** Leads the last figure of the path on. */
    void addToThePath(List<Point2D> points) {
        if (!points.isEmpty()) {
            figure = joined(figure, PaintedPath.boundsOf(points));
        }
    }

    // A place without a size is where the path has gone to and drawn nothing.
    private void endTheFigure() {
        if (figure != null && figure.getWidth() + figure.getHeight() > 0) {
            path = joined(path, figure);
        }
        figure = null;
    }

    void paintThePath(boolean isSeen) {
        endTheFigure();
        if (path != null) {
            paint(path, isSeen);
        }
        path = null;
    }

    /** Forgets a path that is not painted, such as one that cuts off a part of the page. */
    void endThePath() {
        figure = null;
        path = null;
    }

    void addAPicture(List<Point2D> corners, boolean isSeen) {
        paint(PaintedPath.boundsOf(corners), isSeen);
    }

    private void paint(Rectangle2D place, boolean isSeen) {
        if (isSeen) {
            painted = joined(painted, place);
        } else {
            isPartlyHidden = true;
        }
    }

    /** Tells whether something was painted that is not seen. */
    boolean isPartlyHidden() {
        return isPartlyHidden;
    }

    /**
     * Returns the frame around all that is painted and seen, or nothing. The thickness of the lines is not counted. A
     * line that goes straight up or across is one unit thick.
     */
    Optional<Rectangle2D> place() {
        return Optional.ofNullable(painted)
                .map(place -> new Rectangle2D.Double(
                        place.getX(), place.getY(), thick(place.getWidth()), thick(place.getHeight())));
    }

    private static Rectangle2D joined(Rectangle2D one, Rectangle2D other) {
        return one == null ? other : one.createUnion(other);
    }

    private static double thick(double size) {
        return size > 0 ? size : 1;
    }
}
