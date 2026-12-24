package io.github.samitovaekaterina.ilp.materials.pdf;

import java.awt.geom.CubicCurve2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.stream.IntStream;

/** The path a page draws before it is filled, with the rectangles that are seen in it afterwards. */
final class PaintedPath {

    private static final int CORNERS = 4;

    // Beyond them a rectangle is told without a look: a page of a textbook needs a thousandth of them.
    private static final long MOST_POINTS_TO_COMPARE = 25_000_000;

    // Beside curves and leaning lines the paint is looked for on a grid as well.
    private static final int LINES_OF_THE_GRID = 16;

    // The figures of one path with the rectangles told already: each takes a place in the memory.
    private static final int MOST_FIGURES_AT_ONCE = 200_000;

    // Points closer than this are one point: programs round the corners of a rectangle in different ways.
    private final double near;

    private final Path2D.Double path = new Path2D.Double();

    private final List<Figure> figures = new ArrayList<>();

    private Point2D current;

    private int told;

    private long pointsLeftToCompare = MOST_POINTS_TO_COMPARE;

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
        figure.reach(x, y);
        path.lineTo(x, y);
    }

    void curveTo(double x1, double y1, double x2, double y2, double x3, double y3) {
        Figure figure = continuedFigure();
        figure.isStraight = false;
        // How far the curve itself goes: the points that bend it may lie much farther.
        Rectangle2D curve =
                new CubicCurve2D.Double(current.getX(), current.getY(), x1, y1, x2, y2, x3, y3).getBounds2D();
        figure.reach(curve.getMinX(), curve.getMinY());
        figure.reach(curve.getMaxX(), curve.getMaxY());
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
     * empty has none. The paint of a figure inside such a rectangle belongs to that figure alone.
     */
    List<List<Point2D>> filledRectangles(int windingRule, Rectangle2D seen) {
        path.setWindingRule(windingRule);
        // Gathered once: a path may have a hundred thousand figures, and each of them is compared with the others.
        Drawn drawn = new Drawn(
                figures.stream().mapToInt(figure -> figure.points.size()).sum(),
                figures.stream().allMatch(figure -> figure.isUpright(near)),
                figures.stream().map(Figure::bounds).toList(),
                new Lines(new TreeSet<>(), new TreeSet<>()));
        drawn.places.forEach(drawn.lines::add);
        List<List<Point2D>> filled = new ArrayList<>();
        for (Figure figure : figures) {
            List<Point2D> corners = figure.cornersOfARectangle(near);
            if (!corners.isEmpty() && isFilled(figure, corners, seen, drawn)) {
                filled.add(corners);
            }
        }
        told += filled.size();
        return filled;
    }

    /** Tells whether two places have a common part that can be seen. */
    static boolean meet(Rectangle2D one, Rectangle2D other, double near) {
        Rectangle2D common = one.createIntersection(other);
        return common.getWidth() > near && common.getHeight() > near;
    }

    private boolean isFilled(Figure figure, List<Point2D> corners, Rectangle2D seen, Drawn drawn) {
        Rectangle2D own = figure.bounds();
        if (!meet(own, seen, near)) {
            return false;
        }
        boolean isUpright = figure.isUpright(near);
        // The places of the others are looked through for this figure alone: there may be a hundred thousand of them.
        if (figures.size() == 1 && isUpright || isTooMuchToCompare(drawn.places.size())) {
            return true;
        }
        Look look = new Look(shapeOf(corners), seen, placesInside(own, drawn.places), drawn.points);
        Lines lines = drawn.lines.within(own.createIntersection(seen));
        if (!drawn.isUpright) {
            lines.addAGrid();
            // A thin turned frame lies between the lines of the grid, so its border is looked at as well.
            for (Point2D point : justInside(corners)) {
                if (look.findsOwnPaint(point.getX(), point.getY())) {
                    return true;
                }
            }
        }
        // Between two neighbouring lines of upright rectangles the paint is the same everywhere.
        for (double x : middles(lines.across)) {
            for (double y : middles(lines.up)) {
                if (look.findsOwnPaint(x, y)) {
                    return true;
                }
            }
        }
        return look.hasPaint && !look.hasGaps;
    }

    // Counted before the comparing: it takes its time also when it finds the paint.
    private boolean isTooMuchToCompare(int points) {
        pointsLeftToCompare -= points;
        return pointsLeftToCompare < 0;
    }

    private List<Rectangle2D> placesInside(Rectangle2D own, List<Rectangle2D> places) {
        Rectangle2D around = enlarged(own);
        return places.stream()
                .filter(other -> around.contains(other) && !enlarged(other).contains(own))
                .toList();
    }

    // The corners and the middles of the sides, moved to the middle of the rectangle by what counts as one point.
    private List<Point2D> justInside(List<Point2D> corners) {
        Point2D middle = between(corners.get(0), corners.get(2), 0.5);
        List<Point2D> points = new ArrayList<>();
        for (int number = 0; number < CORNERS; number++) {
            Point2D corner = corners.get(number);
            Point2D side = between(corner, corners.get((number + 1) % CORNERS), 0.5);
            for (Point2D point : List.of(corner, side)) {
                points.add(between(point, middle, Math.min(1, near / point.distance(middle))));
            }
        }
        return points;
    }

    private static Point2D between(Point2D from, Point2D to, double share) {
        return new Point2D.Double(
                from.getX() + (to.getX() - from.getX()) * share, from.getY() + (to.getY() - from.getY()) * share);
    }

    /** Looks at a rectangle point by point and keeps what it has seen. */
    private final class Look {

        private final Path2D shape;

        private final Rectangle2D seen;

        private final List<Rectangle2D> inside;

        private final int pointsOfThePath;

        private boolean hasPaint;

        private boolean hasGaps;

        Look(Path2D shape, Rectangle2D seen, List<Rectangle2D> inside, int pointsOfThePath) {
            this.shape = shape;
            this.seen = seen;
            this.inside = inside;
            this.pointsOfThePath = pointsOfThePath;
        }

        /** Tells whether the rectangle has paint of its own here. Beyond the limit any place counts as such. */
        boolean findsOwnPaint(double x, double y) {
            if (isTooMuchToCompare(pointsOfThePath)) {
                return true;
            }
            if (!shape.contains(x, y) || !seen.contains(x, y)) {
                return false;
            }
            boolean isPainted = path.contains(x, y);
            hasPaint |= isPainted;
            hasGaps |= !isPainted;
            return isPainted && inside.stream().noneMatch(place -> place.contains(x, y));
        }
    }

    // A strip narrower than a rounding is no place: neither its paint nor its gap is seen.
    private List<Double> middles(Collection<Double> lines) {
        List<Double> middles = new ArrayList<>();
        Double before = null;
        for (double line : lines) {
            if (before != null && line - before > near) {
                middles.add((before + line) / 2);
            }
            before = line;
        }
        return middles;
    }

    private Rectangle2D enlarged(Rectangle2D place) {
        return new Rectangle2D.Double(
                place.getX() - near, place.getY() - near, place.getWidth() + 2 * near, place.getHeight() + 2 * near);
    }

    private static Path2D shapeOf(List<Point2D> corners) {
        Path2D shape = new Path2D.Double();
        shape.moveTo(corners.getFirst().getX(), corners.getFirst().getY());
        corners.stream().skip(1).forEach(corner -> shape.lineTo(corner.getX(), corner.getY()));
        return shape;
    }

    /** What is told of the whole path at once. */
    private record Drawn(int points, boolean isUpright, List<Rectangle2D> places, Lines lines) {}

    /** The upright and the level lines on which figures begin and end. */
    private record Lines(NavigableSet<Double> across, NavigableSet<Double> up) {

        void add(Rectangle2D place) {
            across.addAll(List.of(place.getMinX(), place.getMaxX()));
            up.addAll(List.of(place.getMinY(), place.getMaxY()));
        }

        Lines within(Rectangle2D place) {
            Lines lines = new Lines(
                    new TreeSet<>(across.subSet(place.getMinX(), true, place.getMaxX(), true)),
                    new TreeSet<>(up.subSet(place.getMinY(), true, place.getMaxY(), true)));
            lines.add(place);
            return lines;
        }

        void addAGrid() {
            addAGrid(across);
            addAGrid(up);
        }

        private static void addAGrid(NavigableSet<Double> lines) {
            double first = lines.first();
            double step = (lines.last() - first) / LINES_OF_THE_GRID;
            IntStream.range(1, LINES_OF_THE_GRID).forEach(number -> lines.add(first + step * number));
        }
    }

    /** One figure of the path: its points in the order they are drawn. */
    private static final class Figure {

        private final List<Point2D> points = new ArrayList<>();

        private double left = Double.POSITIVE_INFINITY;

        private double low = Double.POSITIVE_INFINITY;

        private double right = Double.NEGATIVE_INFINITY;

        private double high = Double.NEGATIVE_INFINITY;

        // Drawn with the order for a rectangle: it stays one also when it is turned.
        private boolean isNamedARectangle;

        private boolean isStraight = true;

        private boolean isClosed;

        Figure(Point2D start) {
            points.add(start);
            reach(start.getX(), start.getY());
        }

        void reach(double x, double y) {
            left = Math.min(left, x);
            low = Math.min(low, y);
            right = Math.max(right, x);
            high = Math.max(high, y);
        }

        Rectangle2D bounds() {
            return new Rectangle2D.Double(left, low, right - left, high - low);
        }

        /** Gives the four corners when the figure is a rectangle, and otherwise nothing. */
        List<Point2D> cornersOfARectangle(double near) {
            List<Point2D> corners = corners(near);
            boolean isRectangle = isStraight
                    && corners.size() == CORNERS
                    && (isNamedARectangle || goesAcrossFirst(corners, near) || goesUpFirst(corners, near));
            return isRectangle ? corners : List.of();
        }

        boolean isUpright(double near) {
            List<Point2D> corners = corners(near);
            return isStraight
                    && corners.size() == CORNERS
                    && (goesAcrossFirst(corners, near) || goesUpFirst(corners, near));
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

        private static boolean goesAcrossFirst(List<Point2D> corners, double near) {
            return isAcross(corners.get(0), corners.get(1), near)
                    && isUp(corners.get(1), corners.get(2), near)
                    && isAcross(corners.get(2), corners.get(3), near)
                    && isUp(corners.get(3), corners.get(0), near);
        }

        private static boolean goesUpFirst(List<Point2D> corners, double near) {
            return isUp(corners.get(0), corners.get(1), near)
                    && isAcross(corners.get(1), corners.get(2), near)
                    && isUp(corners.get(2), corners.get(3), near)
                    && isAcross(corners.get(3), corners.get(0), near);
        }

        private static boolean isAcross(Point2D from, Point2D to, double near) {
            return Math.abs(from.getY() - to.getY()) <= near;
        }

        private static boolean isUp(Point2D from, Point2D to, double near) {
            return Math.abs(from.getX() - to.getX()) <= near;
        }
    }
}
