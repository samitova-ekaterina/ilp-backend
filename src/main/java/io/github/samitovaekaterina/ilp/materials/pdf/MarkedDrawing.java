package io.github.samitovaekaterina.ilp.materials.pdf;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The places of the figures that a part of a page paints by lines and pictures. */
final class MarkedDrawing {

    // More than a line of print has letters; what is painted after them is taken for one figure with the last.
    private static final int MOST_FIGURES = 200;

    private final List<Rectangle2D> path = new ArrayList<>();

    private final List<Rectangle2D> painted = new ArrayList<>();

    private boolean isPartlyHidden;

    /** Begins a new figure of the path. */
    void beginAFigure(List<Point2D> points) {
        // An order without its numbers draws nothing.
        if (!points.isEmpty()) {
            keep(path, PaintedPath.boundsOf(points));
        }
    }

    /** Leads the last figure of the path on. */
    void addToThePath(List<Point2D> points) {
        if (path.isEmpty()) {
            beginAFigure(points);
        } else if (!points.isEmpty()) {
            joinToTheLast(path, PaintedPath.boundsOf(points));
        }
    }

    void paintThePath(boolean isSeen) {
        // A place without a size is where the path has gone to and drawn nothing.
        path.stream()
                .filter(figure -> figure.getWidth() + figure.getHeight() > 0)
                .forEach(figure -> paint(figure, isSeen));
        path.clear();
    }

    private void paint(Rectangle2D figure, boolean isSeen) {
        if (isSeen) {
            keep(painted, figure);
        } else {
            isPartlyHidden = true;
        }
    }

    /** Tells whether a figure was painted that is not seen. */
    boolean isPartlyHidden() {
        return isPartlyHidden;
    }

    /** Forgets a path that is not painted, such as one that cuts off a part of the page. */
    void endThePath() {
        path.clear();
    }

    void addAPicture(List<Point2D> corners, boolean isSeen) {
        paint(PaintedPath.boundsOf(corners), isSeen);
    }

    List<Rectangle2D> figures() {
        return List.copyOf(painted);
    }

    /**
     * Joins the figures that stand over each other, such as a dot and its letter. Puts them from left to right. A line
     * that goes straight up or across is one unit thick.
     */
    static List<Rectangle2D> joined(List<Rectangle2D> figures) {
        List<Rectangle2D> joined = new ArrayList<>();
        figures.stream()
                .sorted(Comparator.comparingDouble(Rectangle2D::getMinX))
                .forEach(figure -> {
                    if (!joined.isEmpty()
                            && figure.getMinX() <= joined.getLast().getMaxX()) {
                        joinToTheLast(joined, figure);
                    } else {
                        joined.add(figure);
                    }
                });
        return joined.stream().map(MarkedDrawing::thick).toList();
    }

    /** Returns the place of all the figures, of which there is at least one. */
    static Rectangle2D whole(List<Rectangle2D> figures) {
        return figures.stream().reduce(Rectangle2D::createUnion).orElseThrow();
    }

    private static void keep(List<Rectangle2D> figures, Rectangle2D figure) {
        if (figures.size() < MOST_FIGURES) {
            figures.add(figure);
        } else {
            joinToTheLast(figures, figure);
        }
    }

    private static void joinToTheLast(List<Rectangle2D> figures, Rectangle2D figure) {
        figures.set(figures.size() - 1, figures.getLast().createUnion(figure));
    }

    private static Rectangle2D thick(Rectangle2D place) {
        return new Rectangle2D.Double(place.getX(), place.getY(), thick(place.getWidth()), thick(place.getHeight()));
    }

    private static double thick(double size) {
        return size > 0 ? size : 1;
    }
}
