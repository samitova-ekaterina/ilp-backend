package io.github.samitovaekaterina.ilp.materials.pdf;

import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Writer;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.filter.FilterFactory;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.io.RandomAccessRead;
import org.apache.pdfbox.io.RandomAccessReadBufferedFile;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDFontDescriptor;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDTransparencyGroup;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;
import org.springframework.stereotype.Component;

/** Reads PDF files with the library PDFBox and is the only class that knows it. */
@Component
public class PdfBoxReader implements PdfReader {

    // Spaces of any kind and control characters, such as a tab; a character without a width does not end a word.
    private static final Pattern BETWEEN_WORDS = Pattern.compile("[\\p{IsWhite_Space}\\p{Cc}]+");

    private static final Pattern INVISIBLE = Pattern.compile("[\\p{IsWhite_Space}\\p{Cf}\\p{Cc}]*");

    // One sign for two or three letters, such as "fi"; other signs keep the form the file gives them.
    private static final Pattern LIGATURE = Pattern.compile("[\\uFB00-\\uFB06]");

    private static final Pattern MARK_OF_A_PART_OF_THE_FONT = Pattern.compile("^[A-Z]{6}\\+");

    // The short words count only with a capital letter: "Academic" is not "Demi".
    private static final Pattern BOLD_NAME = Pattern.compile("(?i:bold)|Black|Heavy|Demi");

    private static final Pattern ITALIC_NAME = Pattern.compile("(?i)italic|oblique");

    private static final float BOLD_WEIGHT = 600;

    // How far a letter goes to the right for each point up; a made italic goes by 0.2 and more.
    private static final double LEAN_OF_ITALIC = 0.125;

    // One sixty-fourth of a point: programs round the corners of a rectangle in different ways.
    private static final double SAME_POINT = 0.015625;

    private static final int CORNERS = 4;

    // A page of a textbook has thousands of them; a file made to hang the server repeats itself without end.
    private static final int MOST_ORDERS_OF_A_PAGE = 1_000_000;

    // A small file may unpack into gigabytes: reading them would hold the server for minutes.
    private static final int MOST_BYTES_OF_A_PAGE = 50_000_000;

    // A page in the smallest print has a tenth of them; one order may write millions and fill the memory.
    private static final int MOST_LETTERS_OF_A_PAGE = 100_000;

    // The packings of orders; the others are for pictures.
    private static final Set<COSName> PACKINGS = Set.of(
            COSName.FLATE_DECODE,
            COSName.FLATE_DECODE_ABBREVIATION,
            COSName.LZW_DECODE,
            COSName.LZW_DECODE_ABBREVIATION,
            COSName.ASCII85_DECODE,
            COSName.ASCII85_DECODE_ABBREVIATION,
            COSName.ASCII_HEX_DECODE,
            COSName.ASCII_HEX_DECODE_ABBREVIATION,
            COSName.RUN_LENGTH_DECODE,
            COSName.RUN_LENGTH_DECODE_ABBREVIATION,
            COSName.CRYPT);

    @Override
    public PdfInspection inspect(Path file, int pagesToSearch) {
        return withDocument(file, (document, pages) -> {
            boolean hasText = false;
            for (int number = 1; number <= Math.min(pages.size(), pagesToSearch) && !hasText; number++) {
                hasText = !linesOf(document, pages.get(number - 1), number).isEmpty();
            }
            return new PdfInspection(pages.size(), hasText);
        });
    }

    @Override
    public PdfDocument read(Path file, BooleanSupplier timeIsLeft) {
        return withDocument(file, (document, pages) -> {
            List<PdfPage> read = new ArrayList<>();
            for (int number = 1; number <= pages.size(); number++) {
                read.add(pageOf(document, pages.get(number - 1), number));
                if (!timeIsLeft.getAsBoolean()) {
                    throw new ReadingTimeExceededException();
                }
            }
            return new PdfDocument(read);
        });
    }

    // The library keeps its working data in a temporary file, not in memory: a file may have 50 MB.
    private static <T> T withDocument(Path file, Reading<T> reading) {
        // The file is opened here: on some damaged files the library fails without closing what it has opened.
        try (RandomAccessRead source = new RandomAccessReadBufferedFile(file);
                PDDocument document = Loader.loadPDF(source, IOUtils.createTempFileOnlyStreamCache())) {
            if (!document.getCurrentAccessPermission().canExtractContent()) {
                throw new ExtractionForbiddenException();
            }
            // Counted one by one: the number named in the file may be wrong.
            List<PDPage> pages = new ArrayList<>();
            document.getPages().forEach(pages::add);
            if (pages.isEmpty()) {
                throw new UnreadablePdfException("it has no pages");
            }
            return reading.of(document, pages);
        } catch (InvalidPasswordException e) {
            throw new PasswordProtectedPdfException();
        } catch (PdfException e) {
            throw e;
        } catch (IOException | RuntimeException | StackOverflowError e) {
            // On a damaged file the library fails in many ways; its message may hold words of the file.
            // The last one: it goes down into the parts of a file by calling itself, however deep they lie.
            throw new UnreadablePdfException(e.getClass().getName());
        }
    }

    private static PdfPage pageOf(PDDocument document, PDPage page, int number) throws IOException {
        // First of all: the reading of the text refuses a page without an end.
        List<PdfLine> lines = linesOf(document, page, number);
        PageFrame frame = new PageFrame(page);
        PageDrawings drawings = new PageDrawings(page, frame);
        drawings.processPage(page);
        return new PdfPage(
                number,
                frame.width(),
                frame.height(),
                lines,
                drawings.images,
                linksOf(page, frame),
                drawings.filledRectangles);
    }

    private static List<PdfLine> linesOf(PDDocument document, PDPage page, int number) throws IOException {
        PageText text = new PageText(new PageFrame(page));
        for (COSStream part : contentsOf(page)) {
            text.work.unpack(part);
        }
        text.setStartPage(number);
        text.setEndPage(number);
        text.writeText(document, Writer.nullWriter());
        return text.lines;
    }

    // An entry that is no part of the contents, such as one the file names and does not have, is passed over.
    private static List<COSStream> contentsOf(PDPage page) {
        COSBase contents = page.getCOSObject().getDictionaryObject(COSName.CONTENTS);
        List<COSStream> parts = new ArrayList<>();
        if (contents instanceof COSStream one) {
            parts.add(one);
        } else if (contents instanceof COSArray several) {
            for (int number = 0; number < several.size(); number++) {
                if (several.getObject(number) instanceof COSStream part) {
                    parts.add(part);
                }
            }
        }
        return parts;
    }

    private static List<PdfLink> linksOf(PDPage page, PageFrame frame) throws IOException {
        List<PdfLink> links = new ArrayList<>();
        for (PDAnnotation annotation : page.getAnnotations()) {
            PDRectangle place = annotation.getRectangle();
            if (place != null
                    && annotation instanceof PDAnnotationLink link
                    && link.getAction() instanceof PDActionURI action
                    && action.getURI() != null) {
                String address = withoutZeroCharacters(action.getURI());
                if (isVisible(address)) {
                    links.add(new PdfLink(
                            address,
                            frame.between(
                                    place.getLowerLeftX(),
                                    place.getLowerLeftY(),
                                    place.getUpperRightX(),
                                    place.getUpperRightY())));
                }
            }
        }
        return links;
    }

    // The database accepts this character neither in a text nor in JSON.
    private static String withoutZeroCharacters(String text) {
        return text.replace("\u0000", "");
    }

    private static boolean isVisible(String text) {
        return !INVISIBLE.matcher(text).matches();
    }

    /** Works with an open document and its pages. */
    @FunctionalInterface
    private interface Reading<T> {
        T of(PDDocument document, List<PDPage> pages) throws IOException;
    }

    /** Turns the points of a file into places on the page as it is seen, turned and cut. */
    private static final class PageFrame {

        private final PDRectangle visible;

        private final int turn;

        PageFrame(PDPage page) {
            PDRectangle named = page.getCropBox();
            // A visible part that lies outside the page leaves nothing of it: then the whole page is seen.
            if (named.getWidth() <= 0 || named.getHeight() <= 0) {
                page.setCropBox(page.getMediaBox());
            }
            visible = page.getCropBox();
            turn = page.getRotation();
        }

        float width() {
            return liesOnItsSide() ? visible.getHeight() : visible.getWidth();
        }

        float height() {
            return liesOnItsSide() ? visible.getWidth() : visible.getHeight();
        }

        PdfRect between(double x1, double y1, double x2, double y2) {
            return betweenInVisible(
                    x1 - visible.getLowerLeftX(),
                    y1 - visible.getLowerLeftY(),
                    x2 - visible.getLowerLeftX(),
                    y2 - visible.getLowerLeftY());
        }

        // The library counts the letters from the corner of the visible part already.
        PdfRect betweenInVisible(double x1, double y1, double x2, double y2) {
            return PdfRect.between(left(x1, y1), top(x1, y1), left(x2, y2), top(x2, y2));
        }

        private float left(double x, double y) {
            return (float)
                    switch (turn) {
                        case 90 -> y;
                        case 180 -> visible.getWidth() - x;
                        case 270 -> visible.getHeight() - y;
                        default -> x;
                    };
        }

        private float top(double x, double y) {
            return (float)
                    switch (turn) {
                        case 90 -> x;
                        case 180 -> y;
                        case 270 -> visible.getWidth() - x;
                        default -> visible.getHeight() - y;
                    };
        }

        private boolean liesOnItsSide() {
            return turn == 90 || turn == 270;
        }
    }

    /** Counts the work a page asks for and refuses a page that would hold the server or fill its memory. */
    private static final class PageWork {

        // The same part may be drawn many times, and each time it is unpacked and read anew.
        private final Map<COSStream, Long> sizes = new IdentityHashMap<>();

        private long bytes;

        private int orders;

        private int letters;

        void unpack(COSStream part) throws IOException {
            Long size = sizes.get(part);
            if (size == null) {
                size = unpackedSizeOf(part);
                sizes.put(part, size);
            }
            bytes += size;
            requireWithin(bytes, MOST_BYTES_OF_A_PAGE);
        }

        void order() {
            requireWithin(++orders, MOST_ORDERS_OF_A_PAGE);
        }

        void letter() {
            requireWithin(++letters, MOST_LETTERS_OF_A_PAGE);
        }

        private static void requireWithin(long amount, int most) {
            if (amount > most) {
                throw new UnreadablePdfException("a page is too large");
            }
        }

        // Unpacked here and not by the library: it keeps the whole of a part packed twice in memory.
        private static long unpackedSizeOf(COSStream part) throws IOException {
            if (!isPackedAsOrders(part)) {
                throw new UnreadablePdfException("the orders of a page are not packed as orders");
            }
            List<COSName> packings = packingsOf(part);
            if (packings.isEmpty()) {
                return part.getLength();
            }
            // Every step counts, not only the last: the library goes through all of them each time.
            long size = 0;
            byte[] left = {};
            for (int step = 0; step < packings.size(); step++) {
                try (InputStream packed = step == 0 ? part.createRawInputStream() : new ByteArrayInputStream(left);
                        LimitedBytes unpacked = new LimitedBytes(size, step < packings.size() - 1)) {
                    FilterFactory.INSTANCE.getFilter(packings.get(step)).decode(packed, unpacked, part, step);
                    size = unpacked.size;
                    left = unpacked.kept.toByteArray();
                }
            }
            return size;
        }

        private static List<COSName> packingsOf(COSStream part) {
            List<COSName> packings = new ArrayList<>();
            COSBase named = part.getFilters();
            if (named instanceof COSName one) {
                packings.add(one);
            } else if (named instanceof COSArray several) {
                for (int step = 0; step < several.size(); step++) {
                    packings.add(several.getObject(step) instanceof COSName one ? one : null);
                }
            }
            return packings;
        }

        // A part packed as a picture holds no orders: it is not drawn, and the rest of the page is read.
        static boolean isPackedAsOrders(COSStream part) {
            return packingsOf(part).stream().allMatch(packing -> packing != null && PACKINGS.contains(packing));
        }
    }

    /** Counts unpacked bytes, those of the earlier steps too, and keeps them for the next step. */
    private static final class LimitedBytes extends OutputStream {

        private final ByteArrayOutputStream kept = new ByteArrayOutputStream();

        private final boolean keeps;

        private long size;

        LimitedBytes(long sizeOfTheEarlierSteps, boolean keeps) {
            this.size = sizeOfTheEarlierSteps;
            this.keeps = keeps;
        }

        @Override
        public void write(int next) {
            write(new byte[] {(byte) next}, 0, 1);
        }

        @Override
        public void write(byte[] part, int from, int length) {
            size += length;
            PageWork.requireWithin(size, MOST_BYTES_OF_A_PAGE);
            if (keeps) {
                kept.write(part, from, length);
            }
        }
    }

    /** Gathers the letters of one page into words and lines. */
    private static final class PageText extends PDFTextStripper {

        private final PageFrame frame;

        // How each letter is painted is known only at the moment it is painted.
        private final Map<TextPosition, PdfFont> fonts = new IdentityHashMap<>();

        private final List<PdfLine> lines = new ArrayList<>();

        private final List<PdfWord> words = new ArrayList<>();

        private final PageWork work = new PageWork();

        PageText(PageFrame frame) {
            this.frame = frame;
            setSortByPosition(true);
            // Lines go down the whole page, also when the file names an order of its own for its columns.
            setShouldSeparateByBeads(false);
        }

        @Override
        protected void processOperator(Operator order, List<COSBase> operands) throws IOException {
            work.order();
            super.processOperator(order, operands);
        }

        @Override
        public void showForm(PDFormXObject form) throws IOException {
            if (PageWork.isPackedAsOrders(form.getCOSObject())) {
                work.unpack(form.getCOSObject());
                super.showForm(form);
            }
        }

        @Override
        public void showTransparencyGroup(PDTransparencyGroup group) throws IOException {
            if (PageWork.isPackedAsOrders(group.getCOSObject())) {
                work.unpack(group.getCOSObject());
                super.showTransparencyGroup(group);
            }
        }

        @Override
        protected void processTextPosition(TextPosition letter) {
            work.letter();
            fonts.put(letter, fontOf(letter));
            super.processTextPosition(letter);
        }

        // One call may bring several words: the library splits at a wide gap, not at a space of the text.
        @Override
        protected void writeString(String text, List<TextPosition> letters) {
            List<TextPosition> word = new ArrayList<>();
            for (TextPosition letter : letters) {
                if (BETWEEN_WORDS
                        .matcher(withoutZeroCharacters(letter.getUnicode()))
                        .matches()) {
                    endWord(word);
                } else {
                    word.add(letter);
                }
            }
            endWord(word);
        }

        @Override
        protected void writeLineSeparator() {
            endLine();
        }

        @Override
        protected void writeParagraphEnd() {
            endLine();
        }

        private void endWord(List<TextPosition> letters) {
            StringBuilder text = new StringBuilder();
            letters.forEach(letter -> text.append(letter.getUnicode()));
            String clean = LIGATURE.matcher(withoutZeroCharacters(text.toString()))
                    .replaceAll(ligature -> Normalizer.normalize(ligature.group(), Normalizer.Form.NFKC));
            if (isVisible(clean)) {
                PdfRect place = letters.stream()
                        .map(this::placeOf)
                        .reduce(PdfRect::with)
                        .orElseThrow();
                words.add(new PdfWord(clean, place, fontOfMost(letters)));
            }
            letters.clear();
        }

        private void endLine() {
            if (!words.isEmpty()) {
                lines.add(new PdfLine(words));
                words.clear();
            }
        }

        private PdfFont fontOfMost(List<TextPosition> letters) {
            Map<PdfFont, Integer> counts = new LinkedHashMap<>();
            letters.forEach(letter -> counts.merge(fonts.get(letter), 1, Integer::sum));
            return Collections.max(counts.entrySet(), Map.Entry.comparingByValue())
                    .getKey();
        }

        private PdfRect placeOf(TextPosition letter) {
            Matrix matrix = letter.getTextMatrix();
            Baseline baseline = new Baseline(matrix);
            double startX = matrix.getTranslateX();
            double startY = matrix.getTranslateY();
            double along = baseline.along(letter.getEndX() - startX, letter.getEndY() - startY);
            double endX = startX + baseline.alongX() * along;
            double endY = startY + baseline.alongY() * along;
            return frame.betweenInVisible(startX, startY, endX, endY)
                    .with(frame.betweenInVisible(
                            startX + baseline.upX(),
                            startY + baseline.upY(),
                            endX + baseline.upX(),
                            endY + baseline.upY()));
        }

        private PdfFont fontOf(TextPosition letter) {
            PDFont font = letter.getFont();
            PDFontDescriptor told = font.getFontDescriptor();
            String name = font.getName() == null
                    ? ""
                    : MARK_OF_A_PART_OF_THE_FONT.matcher(font.getName()).replaceFirst("");
            RenderingMode mode = getGraphicsState().getTextState().getRenderingMode();
            Baseline baseline = new Baseline(letter.getTextMatrix());
            boolean bold = BOLD_NAME.matcher(name).find()
                    || told != null && (told.isForceBold() || told.getFontWeight() >= BOLD_WEIGHT)
                    || mode.isFill() && mode.isStroke();
            boolean italic = ITALIC_NAME.matcher(name).find()
                    || told != null && (told.isItalic() || told.getItalicAngle() != 0)
                    || baseline.lean() > LEAN_OF_ITALIC;
            return new PdfFont(bold, italic, Math.round(baseline.size() * 10) / 10f);
        }
    }

    /** The line a letter stands on, by the matrix it is painted with: its direction and the size above it. */
    private record Baseline(double alongX, double alongY, double upwardX, double upwardY) {

        Baseline(Matrix matrix) {
            this(matrix.getScaleX(), matrix.getShearY(), matrix.getShearX(), matrix.getScaleY());
        }

        double size() {
            return length() == 0 ? 0 : Math.abs(area()) / length();
        }

        // How many times the direction of the line fits into the way; a letter raised over its line ends lower.
        double along(double x, double y) {
            return length() == 0 ? 0 : (x * alongX + y * alongY) / (length() * length());
        }

        double upX() {
            return length() == 0 ? 0 : -alongY * area() / (length() * length());
        }

        double upY() {
            return length() == 0 ? 0 : alongX * area() / (length() * length());
        }

        double lean() {
            return area() == 0 ? 0 : (alongX * upwardX + alongY * upwardY) / Math.abs(area());
        }

        private double length() {
            return Math.hypot(alongX, alongY);
        }

        private double area() {
            return alongX * upwardY - alongY * upwardX;
        }
    }

    /** Finds the pictures and the filled rectangles of one page. */
    private static final class PageDrawings extends PDFGraphicsStreamEngine {

        private final PageFrame frame;

        private final List<PdfRect> images = new ArrayList<>();

        private final List<PdfFilledRectangle> filledRectangles = new ArrayList<>();

        private final Path2D.Double path = new Path2D.Double();

        PageDrawings(PDPage page, PageFrame frame) {
            super(page);
            this.frame = frame;
        }

        @Override
        public void drawImage(PDImage image) {
            Matrix place = getGraphicsState().getCurrentTransformationMatrix();
            Point2D.Float start = place.transformPoint(0, 0);
            Point2D.Float across = place.transformPoint(1, 0);
            Point2D.Float up = place.transformPoint(0, 1);
            Point2D.Float end = place.transformPoint(1, 1);
            images.add(
                    frame.between(start.x, start.y, end.x, end.y).with(frame.between(across.x, across.y, up.x, up.y)));
        }

        @Override
        public void appendRectangle(Point2D p0, Point2D p1, Point2D p2, Point2D p3) {
            path.moveTo(p0.getX(), p0.getY());
            path.lineTo(p1.getX(), p1.getY());
            path.lineTo(p2.getX(), p2.getY());
            path.lineTo(p3.getX(), p3.getY());
        }

        @Override
        public void moveTo(float x, float y) {
            path.moveTo(x, y);
        }

        @Override
        public void lineTo(float x, float y) {
            path.lineTo(x, y);
        }

        @Override
        public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {
            path.curveTo(x1, y1, x2, y2, x3, y3);
        }

        @Override
        public Point2D getCurrentPoint() {
            return path.getCurrentPoint();
        }

        @Override
        public void closePath() {
            // The filling closes every figure itself.
        }

        @Override
        public void endPath() {
            path.reset();
        }

        @Override
        public void strokePath() {
            path.reset();
        }

        @Override
        public void fillPath(int windingRule) {
            addRectanglesOfThePath();
            path.reset();
        }

        @Override
        public void fillAndStrokePath(int windingRule) {
            fillPath(windingRule);
        }

        @Override
        public void clip(int windingRule) {
            // A place is told whole, also when a part of it is cut off from the page.
        }

        @Override
        public void shadingFill(COSName shadingName) {
            // A smooth change of colours is not a mark.
        }

        @Override
        protected void showText(byte[] string) {
            // The text is read by PageText; the letters of some fonts are pictures and would be taken for them here.
        }

        private void addRectanglesOfThePath() {
            List<Point2D> points = new ArrayList<>();
            boolean straight = true;
            double[] point = new double[6];
            for (PathIterator step = path.getPathIterator(null); !step.isDone(); step.next()) {
                switch (step.currentSegment(point)) {
                    case PathIterator.SEG_MOVETO -> {
                        addRectangle(points, straight);
                        points.clear();
                        points.add(new Point2D.Double(point[0], point[1]));
                        straight = true;
                    }
                    case PathIterator.SEG_LINETO -> points.add(new Point2D.Double(point[0], point[1]));
                    case PathIterator.SEG_CUBICTO -> straight = false;
                    default -> throw new IllegalStateException("The path has a step that was not put into it");
                }
            }
            addRectangle(points, straight);
        }

        private void addRectangle(List<Point2D> points, boolean straight) {
            List<Point2D> corners = new ArrayList<>();
            for (Point2D point : points) {
                if (corners.isEmpty() || corners.getLast().distance(point) > SAME_POINT) {
                    corners.add(point);
                }
            }
            if (corners.size() == CORNERS + 1 && corners.getFirst().distance(corners.getLast()) <= SAME_POINT) {
                corners.removeLast();
            }
            if (straight && corners.size() == CORNERS && (goesAcrossFirst(corners) || goesUpFirst(corners))) {
                Point2D start = corners.get(0);
                Point2D opposite = corners.get(2);
                filledRectangles.add(new PdfFilledRectangle(
                        frame.between(start.getX(), start.getY(), opposite.getX(), opposite.getY()), colour()));
            }
        }

        private static boolean goesAcrossFirst(List<Point2D> corners) {
            return isAcross(corners.get(0), corners.get(1))
                    && isUp(corners.get(1), corners.get(2))
                    && isAcross(corners.get(2), corners.get(3))
                    && isUp(corners.get(3), corners.get(0));
        }

        private static boolean goesUpFirst(List<Point2D> corners) {
            return isUp(corners.get(0), corners.get(1))
                    && isAcross(corners.get(1), corners.get(2))
                    && isUp(corners.get(2), corners.get(3))
                    && isAcross(corners.get(3), corners.get(0));
        }

        private static boolean isAcross(Point2D from, Point2D to) {
            return Math.abs(from.getY() - to.getY()) <= SAME_POINT;
        }

        private static boolean isUp(Point2D from, Point2D to) {
            return Math.abs(from.getX() - to.getX()) <= SAME_POINT;
        }

        // A colour that cannot be told must not stop the reading of the whole document.
        private PdfColour colour() {
            PDColor colour = getGraphicsState().getNonStrokingColor();
            try {
                int rgb = colour.toRGB();
                return new PdfColour(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF);
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }
    }
}
