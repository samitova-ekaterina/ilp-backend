package io.github.samitovaekaterina.ilp.materials.pdf;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.function.IntPredicate;

/** Goes over a filled path by upright lines and finds the rectangles of which some paint is seen. */
final class PaintSweep {

    // The smallest first: a figure inside another one always stands before it.
    private final List<Outline> outlines;

    private final IntPredicate isPainted;

    private final Rectangle2D seen;

    private final double near;

    private final List<Edge> edges = new ArrayList<>();

    // The state of the line that is looked along: how many times each figure goes around the place, and which do.
    private final int[] turns;

    private final BitSet around;

    // The rectangles that are not told yet, and what was seen of them.
    private final BitSet asked = new BitSet();

    private final BitSet painted = new BitSet();

    private final BitSet withGaps = new BitSet();

    private long workLeft;

    PaintSweep(List<Outline> outlines, IntPredicate isPainted, Rectangle2D seen, double near, long workLeft) {
        this.outlines = outlines.stream()
                .sorted(Comparator.comparingDouble(Outline::size))
                .toList();
        this.isPainted = isPainted;
        this.seen = seen;
        this.near = near;
        this.workLeft = workLeft;
        this.turns = new int[outlines.size()];
        this.around = new BitSet(outlines.size());
        for (int rank = 0; rank < this.outlines.size(); rank++) {
            Outline outline = this.outlines.get(rank);
            asked.set(rank, outline.isAsked());
            addEdgesOf(outline, rank);
        }
    }

    private void addEdgesOf(Outline outline, int rank) {
        Point2D from = outline.corners().getLast();
        for (Point2D to : outline.corners()) {
            // An upright side is never crossed by an upright line.
            if (Double.compare(from.getX(), to.getX()) != 0) {
                edges.add(new Edge(from.getX(), from.getY(), to.getX(), to.getY(), rank));
            }
            from = to;
        }
    }

    long workLeft() {
        return workLeft;
    }

    /**
     * Returns the keys of the rectangles that are seen. When the work is used up, the rest of them are told without a
     * look.
     */
    List<Integer> keysOfSeen() {
        BitSet told = (BitSet) asked.clone();
        NavigableSet<Double> lines = withCrossings(linesAcross());
        double before = lines.first();
        double start = before;
        for (double line : lines) {
            // Strips thinner than a rounding are looked at together: a curve has many of them side by side.
            if (line - start > near) {
                double from = line - before > near ? before : start;
                lookAlong((from + line) / 2);
                start = line;
            }
            before = line;
        }
        // What is still asked for has no paint of its own; it is seen when the figures inside it cover it whole.
        BitSet hidden = (BitSet) asked.clone();
        if (workLeft >= 0) {
            painted.andNot(withGaps);
            hidden.andNot(painted);
        } else {
            hidden.clear();
        }
        told.andNot(hidden);
        return told.stream().mapToObj(rank -> outlines.get(rank).key()).toList();
    }

    // Between two neighbouring corners the lines of the path keep their order. A leaning side also has a line where it
    // comes to the seen part and where it leaves it: what is seen of a figure may begin and end there.
    private NavigableSet<Double> linesAcross() {
        NavigableSet<Double> lines = new TreeSet<>(List.of(seen.getMinX(), seen.getMaxX()));
        for (Outline outline : outlines) {
            outline.corners().forEach(corner -> lines.add(corner.getX()));
        }
        for (Edge edge : edges) {
            if (edge.isLeaning()) {
                lines.add(edge.xAt(seen.getMinY()));
                lines.add(edge.xAt(seen.getMaxY()));
            }
        }
        return lines.subSet(seen.getMinX(), true, seen.getMaxX(), true);
    }

    // Where two leaning sides cross, the order of the lines changes.
    private NavigableSet<Double> withCrossings(NavigableSet<Double> lines) {
        NavigableSet<Double> all = new TreeSet<>(lines);
        if (edges.stream().anyMatch(Edge::isLeaning)) {
            double before = lines.first();
            for (double line : lines) {
                if (line - before > near && !isTooMuchWork(edges.size())) {
                    addCrossings(before, line, all);
                }
                before = line;
            }
        }
        return all;
    }

    // Puts the sides in the order they have at the right end, beginning with the one at the left end: a side crosses
    // each of those it goes past.
    private void addCrossings(double left, double right, NavigableSet<Double> lines) {
        List<Edge> sides = edges.stream()
                .filter(edge -> edge.isCrossedAt((left + right) / 2))
                .sorted(Comparator.comparingDouble(edge -> edge.yAt(left)))
                .toList();
        List<Edge> ordered = new ArrayList<>();
        for (Edge side : sides) {
            int place = ordered.size();
            while (place > 0 && ordered.get(place - 1).yAt(right) > side.yAt(right)) {
                // Each crossing asks for one more look along all the sides.
                if (isTooMuchWork(edges.size())) {
                    return;
                }
                place--;
                double apart = side.yAt(left) - ordered.get(place).yAt(left);
                double past = ordered.get(place).yAt(right) - side.yAt(right);
                lines.add(left + (right - left) * apart / (apart + past));
            }
            ordered.add(place, side);
        }
    }

    private void lookAlong(double x) {
        if (asked.isEmpty() || isTooMuchWork(edges.size())) {
            return;
        }
        List<Crossing> crossings = edges.stream()
                .filter(edge -> edge.isCrossedAt(x))
                .map(edge -> edge.at(x))
                .sorted(Comparator.comparingDouble(Crossing::y))
                .toList();
        for (int number = 0; number < crossings.size(); number++) {
            Crossing low = crossings.get(number);
            turns[low.rank()] = Integer.sum(turns[low.rank()], low.turn());
            around.set(low.rank(), turns[low.rank()] != 0);
            if (number + 1 < crossings.size() && isAPlaceBetween(low, crossings.get(number + 1))) {
                look();
            }
        }
    }

    // What is thinner than a rounding is no place: neither its paint nor its gap is seen.
    private boolean isAPlaceBetween(Crossing low, Crossing high) {
        double height = Math.min(high.y(), seen.getMaxY()) - Math.max(low.y(), seen.getMinY());
        return height * Math.max(low.levelness(), high.levelness()) > near;
    }

    private void look() {
        if (isTooMuchWork(around.cardinality())) {
            return;
        }
        int sum = around.stream().map(rank -> turns[rank]).sum();
        if (!isPainted.test(sum)) {
            around.stream().filter(asked::get).forEach(withGaps::set);
            return;
        }
        for (int rank = around.nextSetBit(0); rank >= 0 && workLeft >= 0; rank = around.nextSetBit(rank + 1)) {
            if (asked.get(rank)) {
                List<Integer> inside = ranksInside(rank);
                if (inside.isEmpty()) {
                    asked.clear(rank);
                } else {
                    painted.set(rank);
                    withGaps.set(rank, withGaps.get(rank) || isApartFrom(inside, sum));
                }
            }
        }
    }

    // The figures around the place that lie inside the given one, the smallest first.
    private List<Integer> ranksInside(int rank) {
        List<Integer> inside = new ArrayList<>();
        for (int inner = around.nextSetBit(0); inner < rank && workLeft >= 0; inner = around.nextSetBit(inner + 1)) {
            if (isInside(inner, rank)) {
                inside.add(inner);
            }
        }
        return inside;
    }

    // Goes from the smallest figure outwards: where there is no paint on the way, the paint belongs to those before.
    private boolean isApartFrom(List<Integer> inside, int sum) {
        int left = sum;
        for (int number = 0; number < inside.size(); number++) {
            left -= turns[inside.get(number)];
            if (!isPainted.test(left) && isAWayOut(inside, number + 1)) {
                return true;
            }
        }
        return false;
    }

    // Figures that only cross each other are left together: none of them is outside the other.
    private boolean isAWayOut(List<Integer> inside, int left) {
        List<Integer> others = inside.subList(left, inside.size());
        return inside.subList(0, left).stream()
                .allMatch(inner -> others.stream().allMatch(outer -> isInside(inner, outer)));
    }

    private boolean isInside(int inner, int outer) {
        return isTooMuchWork(1) || outlines.get(inner).isInside(outlines.get(outer), near);
    }

    // Counted before the work: it takes its time whatever it finds.
    private boolean isTooMuchWork(int more) {
        workLeft -= more;
        return workLeft < 0;
    }

    /** One figure of the path by its corners; {@code isAsked} names a rectangle that may be told. */
    record Outline(int key, List<Point2D> corners, Rectangle2D place, boolean isAsked) {

        double size() {
            return place.getWidth() * place.getHeight();
        }

        // Two figures in one place are not inside each other.
        boolean isInside(Outline other, double near) {
            return other.holds(this, near) && !holds(other, near);
        }

        // Compared number by number: this is asked millions of times for figures in each other.
        private boolean holds(Outline other, double near) {
            return other.place.getMinX() >= place.getMinX() - near
                    && other.place.getMinY() >= place.getMinY() - near
                    && other.place.getMaxX() <= place.getMaxX() + near
                    && other.place.getMaxY() <= place.getMaxY() + near;
        }
    }

    /** A side of a figure with the direction it is drawn in. */
    private record Edge(double x1, double y1, double x2, double y2, int rank) {

        boolean isLeaning() {
            return Double.compare(y1, y2) != 0;
        }

        boolean isCrossedAt(double x) {
            return x1 < x != x2 < x;
        }

        // On the line of the side, also beyond its ends.
        double xAt(double y) {
            return x1 + (y - y1) * (x2 - x1) / (y2 - y1);
        }

        double yAt(double x) {
            return y1 + (x - x1) * slope();
        }

        private double slope() {
            return (y2 - y1) / (x2 - x1);
        }

        Crossing at(double x) {
            return new Crossing(yAt(x), 1 / Math.hypot(1, slope()), (int) Math.signum(x2 - x1), rank);
        }
    }

    /** A place where a side is crossed: the more the side leans, the less its levelness is. */
    private record Crossing(double y, double levelness, int turn, int rank) {}
}
