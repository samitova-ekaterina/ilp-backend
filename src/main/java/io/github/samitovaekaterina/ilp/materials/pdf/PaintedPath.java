package io.github.samitovaekaterina.ilp.materials.pdf;

import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.FlatteningPathIterator;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** The path a page draws before it is filled, with the rectangles that are seen in it afterwards. */
final class PaintedPath {

    private static final int CORNERS = 4;

    // Beyond it a rectangle is told without a look: a page of a textbook needs a thousandth of it.
    private static final long MOST_WORK = 25_000_000;

    // A curve is looked at as straight lines: it is halved until they leave it by no more than this part of a unit.
    private static final double LEAST_BEND = 0.01;

    private static final int TIMES_A_CURVE_IS_HALVED = 5;

    private static final int LINES_OF_A_CURVE = 32;

    // A path of more lines takes too much memory for the look.
    private static final int MOST_LINES_AT_ONCE = 200_000;

    // The figures of one path with the rectangles told already: each takes a place in the memory.
    private static final int MOST_FIGURES_AT_ONCE = 200_000;

    // Points closer than this are one point: programs round the corners of a rectangle in different ways.
    private final double near;

    private final Path2D.Double path = new Path2D.Double();

    private final List<Figure> figures = new ArrayList<>();

    private Point2D current;

    private int told;

    private long workLeft = MOST_WORK;

    PaintedPath(double near) {
        this.near = near;
    }

    void rectangle(Point2D first, Point2D second, Point2D third, Point2D fourth) {
        moveTo(first.getX(), first.getY());
        lineTo(second.getX(), second.getY());
        lineTo(third.getX(), third.getY());
        lineTo(fourth.getX(), fourth.getY());
        figures.getLast().isNamedARectangle = true;
        close();
    }

    void moveTo(double x, double y) {
        current = new Point2D.Double(x, y);
        figures.add(new Figure(current));
        path.moveTo(x, y);
        // A figure that is not told is forgotten with its path: a map may have any number of them.
        if (figures.size() + told > MOST_FIGURES_AT_ONCE) {
            throw new UnreadablePdfException("a page is too large");
        }
    }

    void lineTo(double x, double y) {
        Figure figure = continuedFigure();
        current = new Point2D.Double(x, y);
        figure.points.add(current);
        path.lineTo(x, y);
    }

    void curveTo(double x1, double y1, double x2, double y2, double x3, double y3) {
        Figure figure = continuedFigure();
        figure.curves.put(
                figure.points.size(), new CubicCurve2D.Double(current.getX(), current.getY(), x1, y1, x2, y2, x3, y3));
        current = new Point2D.Double(x3, y3);
        figure.points.add(current);
        path.curveTo(x1, y1, x2, y2, x3, y3);
    }

    /** Ends the figure. A line after it starts a new one from the point where this one began. */
    void close() {
        if (!figures.isEmpty()) {
            Figure figure = figures.getLast();
            figure.isClosed = true;
            current = figure.points.getFirst();
        }
    }

    private Figure continuedFigure() {
        if (figures.getLast().isClosed) {
            moveTo(current.getX(), current.getY());
        }
        return figures.getLast();
    }

    /** Returns the point the next line starts from, or null when nothing is drawn. */
    Point2D current() {
        return current;
    }

    Rectangle2D bounds() {
        return path.getBounds2D();
    }

    void clear() {
        path.reset();
        figures.clear();
        current = null;
    }

    /**
     * Returns the corners of the filled rectangles of which some paint is seen. A rectangle that the filling leaves
     * empty has none. The paint of a figure inside such a rectangle belongs to that figure alone. A rectangle may lie
     * along the page or along its own drawing, which {@code place} turns.
     */
    List<List<Point2D>> filledRectangles(int windingRule, Rectangle2D seen, AffineTransform place) {
        List<List<Point2D>> corners = figures.stream()
                .map(figure -> meet(boundsOf(figure.points), seen, near)
                        ? figure.cornersOfARectangle(near, place)
                        : List.<Point2D>of())
                .toList();
        List<List<Point2D>> filled = keysOfSeen(corners, windingRule, seen).stream()
                .map(corners::get)
                .toList();
        told += filled.size();
        return filled;
    }

    private List<Integer> keysOfSeen(List<List<Point2D>> corners, int windingRule, Rectangle2D seen) {
        List<Integer> rectangles = IntStream.range(0, corners.size())
                .filter(key -> !corners.get(key).isEmpty())
                .boxed()
                .toList();
        // Counted before they are gathered: a page of curves would fill the memory.
        if (rectangles.isEmpty() || figures.stream().mapToInt(Figure::lines).sum() > MOST_LINES_AT_ONCE) {
            return rectangles;
        }
        List<PaintSweep.Outline> outlines = IntStream.range(0, figures.size())
                .mapToObj(key -> figures.get(key).outline(key, !corners.get(key).isEmpty()))
                .toList();
        PaintSweep sweep = new PaintSweep(
                outlines,
                windingRule == Path2D.WIND_EVEN_ODD ? turns -> turns % 2 != 0 : turns -> turns != 0,
                seen,
                near,
                workLeft);
        List<Integer> keys = sweep.keysOfSeen().stream().sorted().toList();
        workLeft = sweep.workLeft();
        return keys;
    }

    static Rectangle2D boundsOf(List<Point2D> points) {
        Rectangle2D bounds = new Rectangle2D.Double(
                points.getFirst().getX(), points.getFirst().getY(), 0, 0);
        points.forEach(bounds::add);
        return bounds;
    }

    /** Tells whether any part of a turned picture can be seen, and not only of the frame around it. */
    static boolean isSeen(List<Point2D> corners, Rectangle2D seen, double near) {
        if (!meet(boundsOf(corners), seen, near)) {
            return false;
        }
        Path2D shape = new Path2D.Double();
        shape.moveTo(corners.getFirst().getX(), corners.getFirst().getY());
        corners.stream().skip(1).forEach(corner -> shape.lineTo(corner.getX(), corner.getY()));
        Area common = new Area(shape);
        common.intersect(new Area(seen));
        return meet(common.getBounds2D(), seen, near);
    }

    /** Tells whether two places have a common part that can be seen. */
    static boolean meet(Rectangle2D one, Rectangle2D other, double near) {
        Rectangle2D common = one.createIntersection(other);
        return common.getWidth() > near && common.getHeight() > near;
    }

    /** One figure of the path: its points in the order they are drawn. */
    private static final class Figure {

        private final List<Point2D> points = new ArrayList<>();

        // Drawn with the order for a rectangle: it stays one also when it is turned.
        private boolean isNamedARectangle;

        // By the number of the point each of them leads to.
        private final Map<Integer, CubicCurve2D> curves = new HashMap<>();

        private boolean isClosed;

        Figure(Point2D start) {
            points.add(start);
        }

        int lines() {
            return points.size() + curves.size() * LINES_OF_A_CURVE;
        }

        PaintSweep.Outline outline(int key, boolean isAsked) {
            List<Point2D> all = new ArrayList<>();
            for (int number = 0; number < points.size(); number++) {
                if (curves.containsKey(number)) {
                    addLinesOf(curves.get(number), all);
                } else {
                    all.add(points.get(number));
                }
            }
            return new PaintSweep.Outline(key, all, boundsOf(all), isAsked);
        }

        private static void addLinesOf(CubicCurve2D curve, List<Point2D> points) {
            PathIterator lines =
                    new FlatteningPathIterator(curve.getPathIterator(null), LEAST_BEND, TIMES_A_CURVE_IS_HALVED);
            while (!lines.isDone()) {
                double[] point = new double[2];
                lines.currentSegment(point);
                points.add(new Point2D.Double(point[0], point[1]));
                lines.next();
            }
        }

        /** Gives the four corners when the figure is a rectangle, and otherwise nothing. */
        List<Point2D> cornersOfARectangle(double near, AffineTransform place) {
            List<Point2D> corners = corners(near);
            boolean isRectangle = curves.isEmpty()
                    && corners.size() == CORNERS
                    && (isNamedARectangle
                            || goesAlong(corners, new AffineTransform(), near)
                            || goesAlong(corners, place, near));
            return isRectangle ? corners : List.of();
        }

        private List<Point2D> corners(double near) {
            List<Point2D> corners = new ArrayList<>();
            for (Point2D point : points) {
                if (corners.isEmpty() || corners.getLast().distance(point) > near) {
                    corners.add(point);
                }
            }
            if (corners.size() == CORNERS + 1 && corners.getFirst().distance(corners.getLast()) <= near) {
                corners.removeLast();
            }
            return corners;
        }

        // By turns along the two sides of the drawing, beginning with any of them.
        private static boolean goesAlong(List<Point2D> corners, AffineTransform drawing, double near) {
            Point2D across = new Point2D.Double(drawing.getScaleX(), drawing.getShearY());
            Point2D up = new Point2D.Double(drawing.getShearX(), drawing.getScaleY());
            return goesByTurns(corners, across, up, near) || goesByTurns(corners, up, across, near);
        }

        private static boolean goesByTurns(List<Point2D> corners, Point2D first, Point2D second, double near) {
            return isAlong(corners.get(0), corners.get(1), first, near)
                    && isAlong(corners.get(1), corners.get(2), second, near)
                    && isAlong(corners.get(2), corners.get(3), first, near)
                    && isAlong(corners.get(3), corners.get(0), second, near);
        }

        private static boolean isAlong(Point2D from, Point2D to, Point2D direction, double near) {
            double aside = (to.getX() - from.getX()) * direction.getY() - (to.getY() - from.getY()) * direction.getX();
            return Math.abs(aside) <= near * direction.distance(0, 0);
        }
    }
}
