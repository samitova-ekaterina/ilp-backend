package io.github.samitovaekaterina.ilp.materials.pdf;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Optional;

/** The place of what a part of a page paints by lines and pictures. */
final class MarkedDrawing {

    private Rectangle2D path;

    private Rectangle2D painted;

    void addToThePath(List<Point2D> points) {
        // An order without its numbers draws nothing.
        if (!points.isEmpty()) {
            path = with(path, PaintedPath.boundsOf(points));
        }
    }

    void paintThePath() {
        if (path != null) {
            painted = with(painted, path);
        }
        path = null;
    }

    /** Forgets a path that is not painted, such as one that cuts off a part of the page. */
    void endThePath() {
        path = null;
    }

    void addAPicture(List<Point2D> corners) {
        painted = with(painted, PaintedPath.boundsOf(corners));
    }

    /** Returns the place of all that is painted. A line that goes straight up or across is one unit thick. */
    Optional<Rectangle2D> place() {
        return Optional.ofNullable(painted)
                .filter(place -> place.getWidth() + place.getHeight() > 0)
                .map(place -> new Rectangle2D.Double(
                        place.getX(), place.getY(), thick(place.getWidth()), thick(place.getHeight())));
    }

    private static double thick(double size) {
        return size > 0 ? size : 1;
    }

    private static Rectangle2D with(Rectangle2D place, Rectangle2D other) {
        return place == null ? other : place.createUnion(other);
    }
}
