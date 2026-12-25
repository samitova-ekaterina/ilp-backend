package io.github.samitovaekaterina.ilp.materials.pdf;

import io.github.samitovaekaterina.ilp.materials.pdf.MeasuringParser.Limits;
import java.awt.geom.AffineTransform;
import java.awt.geom.GeneralPath;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.io.RandomAccessRead;
import org.apache.pdfbox.io.RandomAccessReadBufferedFile;
import org.apache.pdfbox.io.RandomAccessStreamCache;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDFontDescriptor;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.PDType3Font;
import org.apache.pdfbox.pdmodel.font.PDVectorFont;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDTransparencyGroup;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.action.PDURIDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;
import org.apache.pdfbox.util.Vector;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Reads PDF files with the library PDFBox. */
@Component
public class PdfBoxReader implements PdfReader {

    // Spaces of any kind and control characters, such as a tab; a character without a width does not end a word.
    // A space before an accent belongs to the accent: some files name an accent of its own this way.
    private static final Pattern BETWEEN_WORDS = Pattern.compile("[\\p{IsWhite_Space}\\p{Cc}]+(?!\\p{M})");

    // One sign for two or three letters, such as "fi"; other signs keep the form the file gives them.
    private static final Pattern LIGATURE = Pattern.compile("[\\uFB00-\\uFB06]");

    private static final Pattern MARK_OF_A_PART_OF_THE_FONT = Pattern.compile("^[A-Z]{6}\\+");

    // The standard allows 127; the rest of a longer name is not looked at.
    private static final int LONGEST_NAME_OF_A_FONT = 200;

    // What may stand after a weight in one word of a name. None of them is the end of another.
    private static final List<String> ENDINGS_AFTER_A_WEIGHT = List.of(
            "italics",
            "italic",
            "ital",
            "it",
            "oblique",
            "obl",
            "condensed",
            "cond",
            "extended",
            "extra",
            "ext",
            "narrow",
            "face",
            "webfont",
            "mt",
            "ps",
            "lt",
            "std",
            "sc");

    private static final List<String> ENDS_OF_AN_ITALIC_WORD =
            List.of("italics", "italic", "oblique", "boldit", "boldital", "boldobl");

    // Short names of the look that tell it only as whole words: "Digital" is not such a word.
    private static final Set<String> ITALIC_WORDS = Set.of("it", "ital", "obl");

    private static final Set<String> BOLD_WORDS = Set.of("bold", "semibold", "demibold", "extrabold", "ultrabold");

    // Weights that are whole words of the name: "Academic" and "Blackadder" are not such names.
    private static final Pattern HEAVY_WORD = Pattern.compile("(?:extra|ultra|semi)?(?:black|heavy|demi)");

    // Lighter than the usual weight, though the name holds a word of a heavy one.
    private static final Pattern LIGHT_NAME = Pattern.compile("(?i)demi\\P{L}*light");

    // Between the words of a name: signs, digits and a capital letter after a small one or before the next word.
    private static final Pattern BETWEEN_WORDS_OF_A_NAME =
            Pattern.compile("[^\\p{L}]+|(?<=\\p{Ll})(?=\\p{Lu})|(?<=\\p{Lu})(?=\\p{Lu}\\p{Ll})");

    // The numbers of the order for a rectangle: a corner, the width and the height.
    private static final int SIDES = 4;

    // In sizes of a letter, as most fonts have it: by half of it the next letter begins another word.
    private static final float WIDTH_OF_A_SPACE = 0.25f;

    // The library compares the fonts of neighbouring letters, so a drawn one needs one too.
    private static final PDFont FONT_OF_A_DRAWN_LETTER = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

    private static final double HALF_A_LINE = 0.5;

    // An index is raised by less than this, and the next line stands farther.
    private static final double MOST_RISE_OF_AN_INDEX = 0.75;

    // In sizes of a letter: narrower than any letter, so an index after a letter stands farther.
    private static final double START_OF_A_WORD = 0.125;

    // In sizes of a letter: as deep as a letter goes under its line.
    private static final double LOWEST_OF_A_LINE = -0.25;

    // In sizes of the letters beside it: a letter that begins a chapter goes down for three lines.
    private static final double HIGHEST_LETTER = 5;

    // In the same sizes, for each letter: a wider figure stands for no letter but a line.
    private static final double WIDEST_LETTER = 4;

    // Signs that are lines themselves, of any length: a place for an answer and a dash.
    private static final Pattern LINES = Pattern.compile("[\\p{Pc}\\p{Pd}]*");

    // In units of the page: what is drawn higher is a picture, and the lines beside it are not its own.
    private static final float HIGHEST_LINE = 72;

    // Each drawn figure is compared with each printed letter of its part: a line of print asks for a few thousand.
    private static final long MOST_COMPARISONS_OF_A_PAGE = 1_000_000;

    private static final float BOLD_WEIGHT = 600;

    // How far a letter goes to the right for each point up; a made italic goes by 0.2 and more.
    private static final double LEAN_OF_ITALIC = 0.125;

    // One sixty-fourth of a point: programs round the corners of a rectangle in different ways.
    private static final double SAME_POINT = 0.015625;

    // A page of a textbook has thousands of them; a file made to hang the server repeats itself without end.
    private static final int MOST_ORDERS_OF_A_PAGE = 1_000_000;

    // A page in the smallest print has a tenth of them; one order may write millions and fill the memory.
    private static final int MOST_LETTERS_OF_A_PAGE = 100_000;

    // A program puts a few tens of them into each other; what is cut deeper is told as if it were seen.
    private static final int MOST_STATES_THAT_CUT = 1_000;

    // A page full of links has a tenth of them; one long address may be named by a thousand links.
    private static final int MOST_CHARACTERS_OF_ADDRESSES = 1_000_000;

    // A sheet of a kilometre; a larger unit is a mistake of the file.
    private static final float LARGEST_UNIT = 1_000;

    private final Path workingFolder;

    private final Limits limits;

    /** Keeps the working data of the library in the given folder. The data may hold whole pages of a file. */
    @Autowired
    public PdfBoxReader(@Value("${ilp.materials.upload.working-folder}") String workingFolder) {
        this(workingFolder, Limits.USUAL);
    }

    PdfBoxReader(String workingFolder, Limits limits) {
        this.workingFolder = Path.of(workingFolder);
        this.limits = limits;
    }

    @Override
    public PdfInspection inspect(Path file, int mostPages, BooleanSupplier timeIsLeft) {
        return withDocument(file, timeIsLeft, (document, pages) -> {
            boolean hasText = false;
            Layers layers = Layers.of(document);
            // A file with more pages is refused for their number: what stands on them is not even looked at.
            boolean isSearched = pages.size() <= mostPages;
            for (int number = 1; isSearched && number <= pages.size() && !hasText; number++) {
                hasText = !linesOf(document, layers, pages.get(number - 1), number, timeIsLeft)
                        .isEmpty();
            }
            return new PdfInspection(pages.size(), hasText);
        });
    }

    @Override
    public PdfDocument read(Path file, BooleanSupplier timeIsLeft) {
        return withDocument(file, timeIsLeft, (document, pages) -> {
            List<PdfPage> read = new ArrayList<>();
            Layers layers = Layers.of(document);
            for (int number = 1; number <= pages.size(); number++) {
                read.add(pageOf(document, layers, pages.get(number - 1), number, timeIsLeft));
                requireTime(timeIsLeft);
            }
            return new PdfDocument(read);
        });
    }

    static void requireTime(BooleanSupplier timeIsLeft) {
        if (!timeIsLeft.getAsBoolean()) {
            throw new ReadingTimeExceededException();
        }
    }

    private <T> T withDocument(Path file, BooleanSupplier timeIsLeft, Reading<T> reading) {
        // The file is opened here: on some damaged files the library fails without closing what it has opened.
        try (RandomAccessRead source = opened(file)) {
            return withDocument(source, timeIsLeft, reading);
        } catch (IOException e) {
            throw new UncheckedIOException("The PDF cannot be closed", e);
        } finally {
            MeasuringParser.forgetNames();
        }
    }

    // A file that is not there is a failure of the server and not a fault of the file.
    private static RandomAccessRead opened(Path file) {
        try {
            return new RandomAccessReadBufferedFile(file);
        } catch (IOException e) {
            throw new UncheckedIOException("The PDF cannot be opened", e);
        }
    }

    // The library keeps its working data in a temporary file, not in memory: a file may have 50 MB.
    private RandomAccessStreamCache workingData() {
        try {
            Files.createDirectories(workingFolder);
            return MemoryUsageSetting.setupTempFileOnly()
                    .setTempDir(workingFolder.toFile())
                    .streamCache
                    .create();
        } catch (IOException e) {
            throw new WorkingDataException(e);
        }
    }

    private <T> T withDocument(RandomAccessRead source, BooleanSupplier timeIsLeft, Reading<T> reading) {
        try (PDDocument document = new MeasuringParser(source, this::workingData, limits, timeIsLeft).parse()) {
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
        } catch (PdfException | WorkingDataException e) {
            throw e;
        } catch (IOException | RuntimeException | StackOverflowError e) {
            // On a damaged file the library fails in many ways; its message may hold words of the file.
            // The last one: it goes down into the parts of a file by calling itself, however deep they lie.
            throw new UnreadablePdfException(e.getClass().getName());
        }
    }

    private static PdfPage pageOf(
            PDDocument document, Layers layers, PDPage page, int number, BooleanSupplier timeIsLeft)
            throws IOException {
        // First of all: the reading of the text refuses a page without an end.
        List<PdfLine> lines = linesOf(document, layers, page, number, timeIsLeft);
        PageFrame frame = new PageFrame(page);
        PageDrawings drawings = new PageDrawings(page, frame, layers, new PageWork(timeIsLeft));
        MeasuringParser.startPage(document, contentsOf(page));
        drawings.processPage(page);
        return new PdfPage(
                number,
                frame.width(),
                frame.height(),
                lines,
                drawings.images,
                linksOf(document, layers, page, frame, drawings.work),
                drawings.filledRectangles);
    }

    private static List<PdfLine> linesOf(
            PDDocument document, Layers layers, PDPage page, int number, BooleanSupplier timeIsLeft)
            throws IOException {
        PageText text = textOf(document, page, number, new PageText(page, layers, new PageWork(timeIsLeft), true));
        // Of a given text without its end nobody knows how far it goes: the signs of the page tell themselves.
        return text.replaced == null
                ? text.lines
                : textOf(document, page, number, new PageText(page, layers, new PageWork(timeIsLeft), false)).lines;
    }

    private static PageText textOf(PDDocument document, PDPage page, int number, PageText text) throws IOException {
        MeasuringParser.startPage(document, contentsOf(page));
        text.setStartPage(number);
        text.setEndPage(number);
        text.writeText(document, Writer.nullWriter());
        return text;
    }

    private static void drawn(COSStream part, Drawing drawing) throws IOException {
        MeasuringParser.startOrders(part);
        try {
            drawing.draw();
        } finally {
            MeasuringParser.endOrders(part);
        }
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

    private static List<PdfLink> linksOf(
            PDDocument document, Layers layers, PDPage page, PageFrame frame, PageWork work) throws IOException {
        PDURIDictionary common = document.getDocumentCatalog().getURI();
        String base = common == null || common.getBase() == null ? "" : withoutZeroCharacters(common.getBase());
        List<PdfLink> links = new ArrayList<>();
        for (PDAnnotation annotation : page.getAnnotations()) {
            PDRectangle place = annotation.getRectangle();
            if (place != null
                    && annotation instanceof PDAnnotationLink link
                    && link.getAction() instanceof PDActionURI action
                    && action.getURI() != null
                    && !link.isHidden()
                    && !link.isNoView()
                    && layers.show(annotation.getCOSObject().getCOSDictionary(COSName.OC), work)) {
                String named = withoutZeroCharacters(action.getURI());
                work.address(base.length() + named.length());
                String address = LinkAddress.joined(base, named);
                PdfRect onThePage = frame.between(
                        place.getLowerLeftX(), place.getLowerLeftY(), place.getUpperRightX(), place.getUpperRightY());
                if (!address.isEmpty() && frame.shows(onThePage)) {
                    links.add(new PdfLink(address, onThePage));
                }
            }
        }
        return links;
    }

    // A picture is drawn into a square of one unit, which the page stretches and turns.
    private static List<Point2D> cornersOfAPicture(Matrix place) {
        return List.of(
                place.transformPoint(0, 0),
                place.transformPoint(1, 0),
                place.transformPoint(1, 1),
                place.transformPoint(0, 1));
    }

    // The database accepts this character neither in a text nor in JSON.
    private static String withoutZeroCharacters(String text) {
        return text.replace("\u0000", "");
    }

    /** Says that the server has no place for the working data of the library. */
    private static final class WorkingDataException extends UncheckedIOException {

        WorkingDataException(IOException cause) {
            super("The working data of a PDF has no place on the disk", cause);
        }
    }

    /** Draws a part of a page that has orders of its own. */
    @FunctionalInterface
    private interface Drawing {
        void draw() throws IOException;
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

        // How many points one unit of the page makes; a large sheet is often written in larger units.
        private final float unit;

        PageFrame(PDPage page) {
            unit = page.getUserUnit() <= LARGEST_UNIT ? page.getUserUnit() : 1;
            PDRectangle named = page.getCropBox();
            // A visible part that lies outside the page leaves nothing of it: then the whole page is seen.
            if (named.getWidth() <= 0 || named.getHeight() <= 0) {
                page.setCropBox(page.getMediaBox());
            }
            visible = page.getCropBox();
            turn = page.getRotation();
        }

        float width() {
            return unit * (liesOnItsSide() ? visible.getHeight() : visible.getWidth());
        }

        float height() {
            return unit * (liesOnItsSide() ? visible.getWidth() : visible.getHeight());
        }

        // A place that lies wholly beside the page or has no size is not seen.
        boolean shows(PdfRect place) {
            return PaintedPath.meet(
                    new Rectangle2D.Float(place.left(), place.top(), place.width(), place.height()),
                    new Rectangle2D.Float(0, 0, width(), height()),
                    SAME_POINT);
        }

        float points(double units) {
            return (float) (unit * units);
        }

        // The size of a letter as programs name it, with one digit after the point.
        float roundedPoints(double units) {
            return Math.round(points(units) * 10) / 10f;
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
            return unit
                    * (float)
                            switch (turn) {
                                case 90 -> y;
                                case 180 -> visible.getWidth() - x;
                                case 270 -> visible.getHeight() - y;
                                default -> x;
                            };
        }

        private float top(double x, double y) {
            return unit
                    * (float)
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

        private int orders;

        private long letters;

        private long addresses;

        private long comparisons;

        private final BooleanSupplier timeIsLeft;

        PageWork(BooleanSupplier timeIsLeft) {
            this.timeIsLeft = timeIsLeft;
        }

        void order() {
            requireWithin(++orders, MOST_ORDERS_OF_A_PAGE);
            // Asked here too: one order may take long, as a colour that is counted by a program of the file.
            requireTime(timeIsLeft);
        }

        void letter(String text) {
            // A font may have a table of a million rows, and each letter looks through all of it.
            requireTime(timeIsLeft);
            requireWithinTheMostLetters(Math.max(1, text.length()));
        }

        // One sign may bring a text of any length, and each word of it takes a place in the memory.
        void textInsteadOfSigns(String text) {
            requireWithinTheMostLetters(text.length());
        }

        private void requireWithinTheMostLetters(int more) {
            letters += more;
            requireWithin(letters, MOST_LETTERS_OF_A_PAGE);
        }

        // Tells whether there is work left to compare each printed letter with each figure and with the whole text. The
        // text takes a hundred times less. A page is not refused for them.
        boolean compare(long printed, int figures, int letters) {
            comparisons += printed * figures + printed * letters / 100;
            return comparisons <= MOST_COMPARISONS_OF_A_PAGE;
        }

        void address(int length) {
            addresses += length;
            requireWithin(addresses, MOST_CHARACTERS_OF_ADDRESSES);
        }

        private static void requireWithin(long amount, int most) {
            if (amount > most) {
                throw new UnreadablePdfException("a page is too large");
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

        private final List<Piece> pieces = new ArrayList<>();

        // The text the file gives instead of the signs painted now, or null when there is none.
        private Replaced replaced;

        // How many marked parts are open, and how many of them were open where the drawn part of the page began.
        private int depth;

        private int depthAround;

        // The number of the open marked part whose layer is not seen, or zero.
        private int hiddenDepth;

        private final Layers layers;

        private final Map<TextPosition, Replaced> replacedWith = new IdentityHashMap<>();

        // Looked at once for a font: a name may be as long as the whole file. By what the file says of the font: the
        // library makes the font itself anew each time a part with it is drawn.
        private final Map<COSDictionary, NamedStyle> styles = new IdentityHashMap<>();

        private final PageWork work;

        // Whether the texts the file gives instead of its signs are taken.
        private final boolean takesGivenTexts;

        PageText(PDPage page, Layers layers, PageWork work, boolean takesGivenTexts) {
            this.frame = new PageFrame(page);
            this.layers = layers;
            this.work = work;
            this.takesGivenTexts = takesGivenTexts;
            setSortByPosition(true);
            // Lines go down the whole page, also when the file names an order of its own for its columns.
            setShouldSeparateByBeads(false);
        }

        @Override
        protected void processOperator(Operator order, List<COSBase> operands) throws IOException {
            work.order();
            if (replaced != null) {
                draw(order.getName(), operands);
            }
            int before = depth;
            super.processOperator(order, operands);
            // The library passes over the beginning of a mark that it does not know, but not over its end.
            if ("BDC".equals(order.getName()) && depth == before) {
                beginMarkedContentSequence(COSName.P, new COSDictionary());
            }
        }

        @Override
        public void showForm(PDFormXObject form) throws IOException {
            onItsLayer(form.getCOSObject(), () -> super.showForm(form));
        }

        @Override
        public void showTransparencyGroup(PDTransparencyGroup group) throws IOException {
            onItsLayer(group.getCOSObject(), () -> super.showTransparencyGroup(group));
        }

        // A part with a layer of its own is like a part marked with that layer. Under a given text a hidden one is gone
        // through too, to look for a hidden sign.
        private void onItsLayer(COSStream part, Drawing drawing) throws IOException {
            boolean isSeen = layers.show(part.getCOSDictionary(COSName.OC), work);
            boolean isAskedFor = replaced != null && !replaced.isPartlyHidden();
            if (MeasuringParser.isPackedAsOrders(part) && (isSeen || isAskedFor)) {
                beginAPart(isSeen, COSName.P, new COSDictionary());
                inside(part, drawing);
                endMarkedContentSequence();
            }
        }

        @Override
        public void beginMarkedContentSequence(COSName kind, COSDictionary properties) {
            beginAPart(!COSName.OC.equals(kind) || layers.show(properties, work), kind, properties);
        }

        // Counted before the library joins the texts of a line.
        private void beginAPart(boolean isSeen, COSName kind, COSDictionary properties) {
            depth++;
            if (hiddenDepth == 0 && !isSeen) {
                hiddenDepth = depth;
            }
            // The text stands for the parts inside as well, and the library would forget it at the first of them.
            if (replaced == null) {
                boolean takesTheText = takesGivenTexts && hiddenDepth == 0;
                String text = properties == null || !takesTheText ? null : properties.getString(COSName.ACTUAL_TEXT);
                if (text != null) {
                    work.textInsteadOfSigns(text);
                    replaced = new Replaced(depth, text);
                }
                super.beginMarkedContentSequence(kind, takesTheText ? properties : new COSDictionary());
            }
        }

        @Override
        public void endMarkedContentSequence() {
            // An end without a beginning in the same part of the page ends nothing.
            if (depth == depthAround) {
                return;
            }
            if (replaced == null || replaced.depth == depth) {
                // The text the file gives would tell what is not seen, so the signs that are seen tell themselves.
                boolean isPartlyHidden = replaced != null && replaced.isPartlyHidden();
                List<PaintedSign> seen = isPartlyHidden ? replaced.printed : List.of();
                if (!isPartlyHidden) {
                    endReplaced();
                }
                super.endMarkedContentSequence();
                // Only now: until its end the library puts the given text in the place of the signs.
                seen.forEach(sign -> tell(sign.letter(), sign.font()));
                replaced = null;
            }
            depth--;
            if (hiddenDepth > depth) {
                hiddenDepth = 0;
            }
        }

        private void endReplaced() {
            if (replaced != null) {
                replaced.takeSigns(getCurrentPage(), work, this::drawnLetter);
                replaced.signs.forEach(sign -> fonts.put(sign.letter(), sign.font()));
                for (PaintedSign sign : replaced.signsOfTheLine()) {
                    replacedWith.put(sign.letter(), replaced);
                    super.processTextPosition(sign.letter());
                }
                replaced = null;
            }
        }

        // A drawn part ends what it began: a mistake in it does not reach the rest of the page.
        private void inside(COSStream part, Drawing drawing) throws IOException {
            int before = depthAround;
            depthAround = depth;
            drawn(part, drawing);
            endPartsInside(depthAround);
            depthAround = before;
        }

        private void endPartsInside(int outerDepth) {
            while (depth > outerDepth) {
                endMarkedContentSequence();
            }
        }

        private void draw(String order, List<COSBase> operands) {
            MarkedDrawing drawing = replaced.drawing;
            switch (order) {
                case "m" -> drawing.beginAFigure(pointsOf(numbersOf(operands)));
                case "re" -> drawing.beginAFigure(pointsOf(cornersOf(numbersOf(operands))));
                case "l", "c", "v", "y" -> drawing.addToThePath(pointsOf(numbersOf(operands)));
                case "f", "F", "f*", "S", "s", "B", "B*", "b", "b*" -> drawing.paintThePath(hiddenDepth == 0);
                case "n" -> drawing.endThePath();
                case "BI" -> drawing.addAPicture(cornersOfAPicture(place()), hiddenDepth == 0);
                case "Do" -> {
                    if (!operands.isEmpty()
                            && operands.getFirst() instanceof COSName name
                            && getResources().isImageXObject(name)) {
                        COSDictionary picture = getResources()
                                .getCOSObject()
                                .getCOSDictionary(COSName.XOBJECT)
                                .getCOSDictionary(name);
                        boolean isSeen = hiddenDepth == 0 && layers.show(picture.getCOSDictionary(COSName.OC), work);
                        drawing.addAPicture(cornersOfAPicture(place()), isSeen);
                    }
                }
                default -> {
                    // Neither draws nor paints.
                }
            }
        }

        private Matrix place() {
            return getGraphicsState().getCurrentTransformationMatrix();
        }

        private static List<Double> numbersOf(List<COSBase> operands) {
            return operands.stream()
                    .filter(COSNumber.class::isInstance)
                    .map(number -> (double) ((COSNumber) number).floatValue())
                    .toList();
        }

        private static List<Double> cornersOf(List<Double> rectangle) {
            if (rectangle.size() < SIDES) {
                return List.of();
            }
            double x = rectangle.get(0);
            double y = rectangle.get(1);
            double right = x + rectangle.get(2);
            double top = y + rectangle.get(3);
            return List.of(x, y, right, y, right, top, x, top);
        }

        private List<Point2D> pointsOf(List<Double> numbers) {
            List<Point2D> points = new ArrayList<>();
            for (int number = 1; number < numbers.size(); number += 2) {
                points.add(place().transformPoint(
                                numbers.get(number - 1).floatValue(),
                                numbers.get(number).floatValue()));
            }
            return points;
        }

        // A letter may be drawn as a picture or by lines: the file tells which one it is, and it has no font.
        private PaintedSign drawnLetter(Rectangle2D place, String letters) {
            PDRectangle page = getCurrentPage().getCropBox();
            float height = (float) place.getHeight();
            float left = (float) place.getX();
            float low = (float) place.getY();
            float width = (float) place.getWidth();
            TextPosition letter = new TextPosition(
                    getCurrentPage().getRotation(),
                    page.getWidth(),
                    page.getHeight(),
                    new Matrix(height, 0, 0, height, left, low),
                    left + width,
                    low,
                    Math.min(height, HIGHEST_LINE),
                    width,
                    Math.min(height, HIGHEST_LINE) * WIDTH_OF_A_SPACE,
                    "",
                    new int[] {0},
                    FONT_OF_A_DRAWN_LETTER,
                    height,
                    Math.round(height));
            return new PaintedSign(letter, letters, new PdfFont(false, false, frame.roundedPoints(height)), true);
        }

        private void tell(TextPosition letter, PdfFont font) {
            fonts.put(letter, font);
            super.processTextPosition(letter);
        }

        @Override
        protected void processTextPosition(TextPosition letter) {
            work.letter(letter.getUnicode());
            // What the reader of the file does not see on the page, such as the answers of an exercise, is not told.
            if (replaced == null && hiddenDepth == 0) {
                tell(letter, fontOf(letter));
            } else if (replaced != null) {
                replaced.print(new PaintedSign(letter, letter.getUnicode(), fontOf(letter), false), hiddenDepth == 0);
            }
        }

        @Override
        protected void writeString(String text, List<TextPosition> letters) {
            boolean startsAWord = true;
            for (TextPosition letter : letters) {
                Replaced group = replacedWith.get(letter);
                // The given text comes with the first sign, and the others bring none.
                if (group == null || !letter.getUnicode().isEmpty()) {
                    pieces.add(pieceOf(letter, group, startsAWord));
                    startsAWord = false;
                    if (group != null) {
                        group.isTold = true;
                    }
                } else if (group.isTold) {
                    // What stands right after such a sign goes on with the given text.
                    startsAWord = false;
                }
            }
        }

        private static Piece pieceOf(TextPosition letter, Replaced group, boolean startsAWord) {
            String text = withoutZeroCharacters(letter.getUnicode());
            return group == null
                    ? new Piece(text, startsAWord, List.of(letter), PlacesOfCharacters.evenly(text, 1))
                    : new Piece(
                            text,
                            startsAWord,
                            group.signs.stream().map(PaintedSign::letter).toList(),
                            PlacesOfCharacters.of(
                                    text,
                                    group.signs.stream().map(PaintedSign::text).toList(),
                                    group.printed.stream().anyMatch(PaintedSign::isBlank)));
        }

        private void addWordsOf(Piece piece, List<Sign> word) {
            Matcher space = BETWEEN_WORDS.matcher(piece.text());
            int start = 0;
            while (space.find()) {
                addPart(word, piece, start, space.start());
                endWord(word);
                start = space.end();
            }
            addPart(word, piece, start, piece.text().length());
        }

        private void addPart(List<Sign> word, Piece piece, int start, int end) {
            // A space at the end of the text ends a word and begins none.
            if (start == end && !piece.text().isEmpty()) {
                return;
            }
            List<TextPosition> signs = piece.signs();
            String left = piece.text().substring(start, end);
            double from = piece.places().start(start);
            double to = piece.places().end(end);
            TextPosition first = null;
            for (int number = (int) from; number < to; number++) {
                TextPosition letter = signs.get(number);
                // A text may stand instead of signs of two lines: a word is told where it begins. A drawn letter has no
                // line of its own: a dash lies over it, and a comma under it.
                if (!isDrawn(letter)) {
                    first = first == null ? letter : first;
                    if (!isOnTheLineOf(first, letter)) {
                        break;
                    }
                }
                PdfRect place = placeOf(letter, Math.max(0, from - number), Math.min(1, to - number));
                word.add(new Sign(left, place, fonts.get(letter)));
                left = "";
            }
        }

        private static boolean isDrawn(TextPosition letter) {
            return letter.getFont() == FONT_OF_A_DRAWN_LETTER;
        }

        // The next line goes back to its beginning or stands farther away; an index raised over the line goes on.
        private static boolean isOnTheLineOf(TextPosition first, TextPosition letter) {
            Matrix start = first.getTextMatrix();
            double x = letter.getTextMatrix().getTranslateX() - start.getTranslateX();
            double y = letter.getTextMatrix().getTranslateY() - start.getTranslateY();
            Baseline line = new Baseline(start);
            double most = line.along(x, y) > START_OF_A_WORD ? MOST_RISE_OF_AN_INDEX : HALF_A_LINE;
            return line.above(x, y) < most;
        }

        @Override
        protected void writeLineSeparator() {
            endLine();
        }

        @Override
        protected void writeParagraphEnd() {
            endLine();
        }

        private void endWord(List<Sign> word) {
            StringBuilder text = new StringBuilder();
            word.forEach(sign -> text.append(sign.text()));
            String clean = LIGATURE.matcher(text)
                    .replaceAll(ligature -> Normalizer.normalize(ligature.group(), Normalizer.Form.NFKC));
            if (VisibleText.isVisible(clean)) {
                PdfRect place =
                        word.stream().map(Sign::place).reduce(PdfRect::with).orElseThrow();
                words.add(new PdfWord(clean, place, fontOfMost(word)));
            }
            word.clear();
        }

        private void endLine() {
            List<Sign> word = new ArrayList<>();
            for (Piece piece : pieces) {
                if (piece.startsAWord()) {
                    endWord(word);
                }
                addWordsOf(piece, word);
            }
            endWord(word);
            pieces.clear();
            if (!words.isEmpty()) {
                lines.add(new PdfLine(words));
                words.clear();
            }
        }

        private static PdfFont fontOfMost(List<Sign> word) {
            Map<PdfFont, Integer> counts = new LinkedHashMap<>();
            word.forEach(sign -> counts.merge(sign.font(), 1, Integer::sum));
            return Collections.max(counts.entrySet(), Map.Entry.comparingByValue())
                    .getKey();
        }

        // The place of a part of a letter; the shares are counted along its line.
        private PdfRect placeOf(TextPosition letter, double fromShare, double toShare) {
            Matrix matrix = letter.getTextMatrix();
            Baseline baseline = new Baseline(matrix);
            double along = baseline.along(
                    letter.getEndX() - matrix.getTranslateX(), letter.getEndY() - matrix.getTranslateY());
            double startX = matrix.getTranslateX() + baseline.alongX() * along * fromShare;
            double startY = matrix.getTranslateY() + baseline.alongY() * along * fromShare;
            double endX = matrix.getTranslateX() + baseline.alongX() * along * toShare;
            double endY = matrix.getTranslateY() + baseline.alongY() * along * toShare;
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
            NamedStyle named = styles.computeIfAbsent(font.getCOSObject(), said -> NamedStyle.of(font));
            RenderingMode mode = getGraphicsState().getTextState().getRenderingMode();
            Baseline baseline = new Baseline(letter.getTextMatrix());
            boolean bold = named.bold()
                    || told != null && (told.isForceBold() || told.getFontWeight() >= BOLD_WEIGHT)
                    || mode.isFill() && mode.isStroke();
            boolean italic = named.italic()
                    || told != null && (told.isItalic() || told.getItalicAngle() != 0)
                    || baseline.lean() > LEAN_OF_ITALIC;
            return new PdfFont(bold, italic, frame.roundedPoints(baseline.size()));
        }
    }

    /** A text and the signs painted for it, several when the file gives a text instead of them. */
    private record Piece(String text, boolean startsAWord, List<TextPosition> signs, PlacesOfCharacters places) {}

    /** Makes a sign of a drawn figure. */
    @FunctionalInterface
    private interface DrawnSign {
        PaintedSign of(Rectangle2D place, String letters);
    }

    /** A painted sign with the text it has by itself, before the library puts the given one there. */
    private record PaintedSign(TextPosition letter, String text, PdfFont font, boolean isDrawn) {

        // Spaces say nothing of the place of a word, wherever they are painted.
        boolean isBlank() {
            return !text.isEmpty()
                    && text.codePoints()
                            .allMatch(character -> Character.isSpaceChar(character)
                                    || Character.getType(character) == Character.FORMAT);
        }

        boolean hasLetters() {
            return VisibleText.isVisible(text);
        }
    }

    /** A part of the page with a text given instead of its signs. */
    private static final class Replaced {

        private final List<PaintedSign> printed = new ArrayList<>();

        // The signs that stand for the text, known when the part ends.
        private List<PaintedSign> signs = List.of();

        private final MarkedDrawing drawing = new MarkedDrawing();

        // How many marked parts were open around it and with it.
        private final int depth;

        private final String text;

        private boolean hasHiddenSigns;

        // Whether its text is among the pieces already: its signs may be painted in any order.
        private boolean isTold;

        Replaced(int depth, String text) {
            this.depth = depth;
            this.text = text;
        }

        // A space that is not seen hides nothing.
        void print(PaintedSign sign, boolean isSeen) {
            if (isSeen) {
                printed.add(sign);
            } else if (!sign.isBlank()) {
                hasHiddenSigns = true;
            }
        }

        boolean isPartlyHidden() {
            return hasHiddenSigns || drawing.isPartlyHidden();
        }

        // The signs that tell the library where the text stands. A drawn letter may be low or high: it tells the place
        // when nothing is printed, not even a space.
        List<PaintedSign> signsOfTheLine() {
            List<PaintedSign> ofTheText =
                    signs.stream().filter(sign -> !sign.isDrawn()).toList();
            if (!ofTheText.isEmpty()) {
                return ofTheText;
            }
            return printed.isEmpty() ? signs : printed;
        }

        void takeSigns(PDPage page, PageWork work, DrawnSign drawn) {
            List<PaintedSign> withLetters =
                    printed.stream().filter(PaintedSign::hasLetters).toList();
            String letters = PlacesOfCharacters.letters(text);
            List<PaintedSign> withoutSpaces =
                    printed.stream().filter(sign -> !sign.isBlank()).toList();
            signs = withoutSpaces.isEmpty() ? printed : withoutSpaces;
            if (letters.isEmpty()) {
                return;
            }
            if (lettersOf(withLetters).equals(letters)) {
                signs = withLetters;
            } else if (work.compare(withLetters.size(), drawing.figures().size(), letters.length())
                    && withoutSpaces.stream().allMatch(PaintedSign::hasLetters)) {
                List<PaintedSign> together = withDrawn(withLetters, letters, page, drawn);
                signs = together.isEmpty() ? signs : together;
            }
        }

        private static String lettersOf(List<PaintedSign> signs) {
            return signs.stream()
                    .map(sign -> PlacesOfCharacters.letters(sign.text()))
                    .collect(Collectors.joining());
        }

        // The letters that are not printed are looked for in the drawing; nothing when they are not all found.
        private List<PaintedSign> withDrawn(
                List<PaintedSign> withLetters, String letters, PDPage page, DrawnSign drawn) {
            NavigableMap<Integer, List<Rectangle2D>> places = placesAmong(withLetters, page);
            if (places.isEmpty()) {
                return List.of();
            }
            List<String> runs = new ArrayList<>();
            int start = 0;
            for (int place : places.keySet()) {
                runs.add(lettersOf(withLetters.subList(start, place)));
                start = place;
            }
            runs.add(lettersOf(withLetters.subList(start, withLetters.size())));
            List<String> missing = DrawnLetters.between(letters, runs);
            if (missing.isEmpty()
                    || !withLetters.isEmpty()
                            && areTooWide(List.copyOf(places.values()), missing, sizeOf(withLetters.getFirst()))) {
                return List.of();
            }
            List<String> words = BETWEEN_WORDS
                    .splitAsStream(text)
                    .map(PlacesOfCharacters::letters)
                    .toList();
            List<PaintedSign> together = new ArrayList<>();
            int before = 0;
            start = 0;
            for (Map.Entry<Integer, List<Rectangle2D>> place : places.entrySet()) {
                together.addAll(withLetters.subList(start, place.getKey()));
                start = place.getKey();
                before += runs.removeFirst().length();
                String lettersOfThePlace = missing.removeFirst();
                together.addAll(signsOf(place.getValue(), lettersOfThePlace, before, words, drawn));
                before += lettersOfThePlace.length();
            }
            together.addAll(withLetters.subList(start, withLetters.size()));
            return together;
        }

        private static double sizeOf(PaintedSign sign) {
            return new Baseline(sign.letter().getTextMatrix()).size();
        }

        private static boolean areTooWide(List<List<Rectangle2D>> places, List<String> missing, double size) {
            return IntStream.range(0, missing.size())
                    .filter(place -> !LINES.matcher(missing.get(place)).matches())
                    .anyMatch(place -> MarkedDrawing.joined(places.get(place)).stream()
                                    .mapToDouble(Rectangle2D::getWidth)
                                    .sum()
                            > WIDEST_LETTER
                                    * size
                                    * PlacesOfCharacters.charactersOf(missing.get(place))
                                            .size());
        }

        private static List<PaintedSign> signsOf(
                List<Rectangle2D> figures, String letters, int before, List<String> words, DrawnSign drawn) {
            if (letters.isEmpty()) {
                return List.of();
            }
            List<Rectangle2D> joined = MarkedDrawing.joined(figures);
            List<String> parts = DrawnLetters.dividedBetween(joined.size(), letters, before, words);
            if (parts.size() < joined.size()) {
                return List.of(drawn.of(MarkedDrawing.whole(joined), letters));
            }
            return IntStream.range(0, parts.size())
                    .mapToObj(number -> drawn.of(joined.get(number), parts.get(number)))
                    .toList();
        }

        // The figures by the number of the printed letters before them, counted from the corner that is seen.
        private NavigableMap<Integer, List<Rectangle2D>> placesAmong(List<PaintedSign> withLetters, PDPage page) {
            PDRectangle visible = page.getCropBox();
            List<PrintedPlace> letters = withLetters.stream()
                    .map(sign -> PrintedPlace.of(sign.letter()))
                    .toList();
            NavigableMap<Integer, List<Rectangle2D>> places = new TreeMap<>();
            for (Rectangle2D painted : drawing.figures()) {
                Rectangle2D figure = new Rectangle2D.Double(
                        painted.getX() - visible.getLowerLeftX(),
                        painted.getY() - visible.getLowerLeftY(),
                        painted.getWidth(),
                        painted.getHeight());
                List<Beside> seen =
                        letters.stream().map(letter -> letter.see(figure)).toList();
                if (seen.isEmpty() || isALetter(seen)) {
                    int before = seen.size();
                    while (before > 0 && !seen.get(before - 1).isAfterTheLetter()) {
                        before--;
                    }
                    places.computeIfAbsent(before, number -> new ArrayList<>()).add(figure);
                }
            }
            return places;
        }

        // Stands on a line of the printed letters and has a height of a letter. What goes through one of them, or under
        // or over it, is a line, a frame or a background.
        private static boolean isALetter(List<Beside> seen) {
            return seen.stream().anyMatch(place -> place.isOnTheLine() && place.isAsHighAsALetter())
                    && seen.stream().noneMatch(place -> place.isOnTheLine() && place.goesPastTheMiddle());
        }
    }

    /** Where a printed letter begins, its line and how far it goes along the line. */
    private record PrintedPlace(Baseline line, double x, double y, double width) {

        static PrintedPlace of(TextPosition letter) {
            Matrix matrix = letter.getTextMatrix();
            Baseline line = new Baseline(matrix);
            double x = matrix.getTranslateX();
            double y = matrix.getTranslateY();
            return new PrintedPlace(line, x, y, line.along(letter.getEndX() - x, letter.getEndY() - y));
        }

        Beside see(Rectangle2D figure) {
            double[] acrosses = {figure.getMinX() - x, figure.getMaxX() - x};
            double[] ups = {figure.getMinY() - y, figure.getMaxY() - y};
            double left = Double.POSITIVE_INFINITY;
            double right = Double.NEGATIVE_INFINITY;
            double low = Double.POSITIVE_INFINITY;
            double high = Double.NEGATIVE_INFINITY;
            for (double across : acrosses) {
                for (double up : ups) {
                    left = Math.min(left, line.along(across, up));
                    right = Math.max(right, line.along(across, up));
                    low = Math.min(low, line.over(across, up));
                    high = Math.max(high, line.over(across, up));
                }
            }
            return new Beside(left - width / 2, right - width / 2, low, high, width);
        }
    }

    /** Where a figure stands by a printed letter: from its middle and its line, in its sizes. */
    private record Beside(double left, double right, double low, double high, double width) {

        boolean isOnTheLine() {
            return high >= LOWEST_OF_A_LINE && low < 1;
        }

        boolean isAsHighAsALetter() {
            return high - low <= HIGHEST_LETTER;
        }

        boolean goesPastTheMiddle() {
            return left < 0 && right > 0;
        }

        // On the same line, what is more to the right; on another line, what is lower.
        boolean isAfterTheLetter() {
            return high < LOWEST_OF_A_LINE || isOnTheLine() && left + right > -width;
        }
    }

    /** What the name of a font tells about its look. */
    private record NamedStyle(boolean bold, boolean italic) {

        static NamedStyle of(PDFont font) {
            String told = font.getName() == null ? "" : font.getName();
            String name = MARK_OF_A_PART_OF_THE_FONT
                    .matcher(told.substring(0, Math.min(told.length(), LONGEST_NAME_OF_A_FONT)))
                    .replaceFirst("");
            List<String> words = BETWEEN_WORDS_OF_A_NAME
                    .splitAsStream(name)
                    .map(word -> word.toLowerCase(Locale.ROOT))
                    .flatMap(NamedStyle::endingByEnding)
                    .toList();
            boolean heavy = !LIGHT_NAME.matcher(name).find()
                    && words.stream().anyMatch(word -> HEAVY_WORD.matcher(word).matches());
            // At the end of a word: "arialbold" is such a word, "Humboldt" is not, and "Kobold-Regular" says so itself.
            boolean isRegular = words.contains("regular");
            boolean bold =
                    words.stream().anyMatch(word -> BOLD_WORDS.contains(word) || !isRegular && word.endsWith("bold"));
            return new NamedStyle(
                    heavy || bold,
                    words.stream()
                            .anyMatch(word -> ITALIC_WORDS.contains(word)
                                    || ENDS_OF_AN_ITALIC_WORD.stream().anyMatch(word::endsWith)));
        }

        // The word, then what is left of it without the last ending, and so on: "bolditalicmt", "bolditalic", "bold".
        private static Stream<String> endingByEnding(String word) {
            return Stream.iterate(word, Objects::nonNull, NamedStyle::withoutTheLastEnding);
        }

        private static String withoutTheLastEnding(String word) {
            return ENDINGS_AFTER_A_WEIGHT.stream()
                    .filter(word::endsWith)
                    .findFirst()
                    .map(ending -> word.substring(0, word.length() - ending.length()))
                    .orElse(null);
        }
    }

    /** A painted sign of a word with its characters, or with none when they came with an earlier sign. */
    private record Sign(String text, PdfRect place, PdfFont font) {}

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

        // How far the way leads from the line, up or down, in sizes of a letter.
        double above(double x, double y) {
            return Math.abs(over(x, y));
        }

        // The same with a minus for the way down.
        double over(double x, double y) {
            return size() == 0 ? 0 : (x * upX() + y * upY()) / (size() * size());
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

    /** Tells which layers of a document are seen when it is opened. */
    private static final class Layers {

        private final Set<COSDictionary> on = Collections.newSetFromMap(new IdentityHashMap<>());

        private final Set<COSDictionary> off = Collections.newSetFromMap(new IdentityHashMap<>());

        private final boolean areSeenUsually;

        private Layers(COSDictionary settings) {
            areSeenUsually = !COSName.OFF.equals(settings.getCOSName(COSName.BASE_STATE));
            on.addAll(dictionariesOf(settings.getDictionaryObject(COSName.ON)));
            off.addAll(dictionariesOf(settings.getDictionaryObject(COSName.OFF)));
        }

        static Layers of(PDDocument document) {
            COSDictionary all = document.getDocumentCatalog().getCOSObject().getCOSDictionary(COSName.OCPROPERTIES);
            COSDictionary settings = all == null ? null : all.getCOSDictionary(COSName.D);
            return new Layers(settings == null ? new COSDictionary() : settings);
        }

        // A layer, or a rule about several of them. Nothing says that a part belongs to no layer.
        boolean show(COSDictionary layer, PageWork work) {
            if (layer == null) {
                return true;
            }
            if (!COSName.OCMD.equals(layer.getCOSName(COSName.TYPE))) {
                return isOn(layer);
            }
            COSArray rule = layer.getCOSArray(COSName.VE);
            return rule != null && rule.size() > 0 ? isTrue(rule, work) : showTogether(layer);
        }

        private boolean showTogether(COSDictionary several) {
            List<COSDictionary> layers = dictionariesOf(several.getDictionaryObject(COSName.OCGS));
            COSName policy = several.getCOSName(COSName.P);
            if (layers.isEmpty()) {
                return true;
            }
            if (COSName.ALL_ON.equals(policy)) {
                return layers.stream().allMatch(this::isOn);
            }
            if (COSName.ANY_OFF.equals(policy)) {
                return !layers.stream().allMatch(this::isOn);
            }
            if (COSName.ALL_OFF.equals(policy)) {
                return layers.stream().noneMatch(this::isOn);
            }
            return layers.stream().anyMatch(this::isOn);
        }

        // The first member names what is done with the rest: they are layers or rules of the same kind.
        private boolean isTrue(COSArray rule, PageWork work) {
            // A rule may name another one many times, so each of them counts as an order.
            work.order();
            return switch (rule.getName(0, "")) {
                case "And" -> membersOf(rule).allMatch(member -> isTrue(member, work));
                case "Or" -> membersOf(rule).anyMatch(member -> isTrue(member, work));
                case "Not" -> membersOf(rule).noneMatch(member -> isTrue(member, work));
                default -> true;
            };
        }

        // Read one by one: a list of them would be kept for every level of a rule that names itself.
        private static Stream<COSBase> membersOf(COSArray rule) {
            return IntStream.range(1, rule.size()).mapToObj(rule::getObject);
        }

        private boolean isTrue(COSBase member, PageWork work) {
            return member instanceof COSArray rule
                    ? isTrue(rule, work)
                    : !(member instanceof COSDictionary layer) || isOn(layer);
        }

        // The usage of a layer may hide it from a reader of the page and leave it for the print.
        private boolean isOn(COSDictionary layer) {
            COSDictionary usage = layer.getCOSDictionary(COSName.USAGE);
            COSDictionary view = usage == null ? null : usage.getCOSDictionary(COSName.VIEW);
            boolean isHiddenOnTheScreen = view != null && COSName.OFF.equals(view.getCOSName(COSName.VIEW_STATE));
            return !isHiddenOnTheScreen && !off.contains(layer) && (areSeenUsually || on.contains(layer));
        }

        private static List<COSDictionary> dictionariesOf(COSBase named) {
            if (named instanceof COSDictionary one) {
                return List.of(one);
            }
            List<COSDictionary> several = new ArrayList<>();
            if (named instanceof COSArray members) {
                for (int number = 0; number < members.size(); number++) {
                    if (members.getObject(number) instanceof COSDictionary member) {
                        several.add(member);
                    }
                }
            }
            return several;
        }
    }

    /** Finds the pictures and the filled rectangles of one page that are seen on it. */
    private static final class PageDrawings extends PDFGraphicsStreamEngine {

        private final PageFrame frame;

        private final List<PdfRect> images = new ArrayList<>();

        private final List<PdfFilledRectangle> filledRectangles = new ArrayList<>();

        private final PaintedPath path;

        // One sixty-fourth of a point in the units of the page.
        private final double near;

        private final PageWork work;

        private boolean cutsOff;

        // The letters painted now that will cut off what is drawn after them, or null when there are none.
        private Rectangle2D cuttingLetters;

        private final Map<COSDictionary, Map<Integer, Rectangle2D>> outlines = new IdentityHashMap<>();

        private final Layers layers;

        // How many marked parts are open, how many of them were open where the drawn part of the page began, and the
        // number of the one whose layer is not seen, or zero.
        private int depth;

        private int depthAround;

        private int hiddenDepth;

        PageDrawings(PDPage page, PageFrame frame, Layers layers, PageWork work) {
            super(page);
            this.frame = frame;
            this.layers = layers;
            this.work = work;
            this.near = SAME_POINT / frame.points(1);
            this.path = new PaintedPath(near);
        }

        @Override
        protected void processOperator(Operator order, List<COSBase> operands) throws IOException {
            work.order();
            int before = depth;
            super.processOperator(order, operands);
            // The library passes over the beginning of a mark that it does not know, but not over its end.
            if ("BDC".equals(order.getName()) && depth == before) {
                beginMarkedContentSequence(COSName.P, new COSDictionary());
            }
        }

        @Override
        public void showTransparencyGroup(PDTransparencyGroup group) throws IOException {
            // Inside a group the opacity is counted anew: what the whole group has is known only here.
            if (isOpaque() && isShown(group)) {
                inside(group.getCOSObject(), () -> super.showTransparencyGroup(group));
            }
        }

        @Override
        public void showForm(PDFormXObject form) throws IOException {
            if (isShown(form)) {
                inside(form.getCOSObject(), () -> super.showForm(form));
            }
        }

        private boolean isShown(PDFormXObject form) {
            return isShown(form.getCOSObject().getCOSDictionary(COSName.OC))
                    && MeasuringParser.isPackedAsOrders(form.getCOSObject());
        }

        // A part of the page on a layer of its own; everything around it must be seen as well.
        private boolean isShown(COSDictionary layer) {
            return hiddenDepth == 0 && layers.show(layer, work);
        }

        @Override
        public void beginMarkedContentSequence(COSName kind, COSDictionary properties) {
            depth++;
            if (hiddenDepth == 0 && COSName.OC.equals(kind) && !layers.show(properties, work)) {
                hiddenDepth = depth;
            }
        }

        @Override
        public void endMarkedContentSequence() {
            // An end without a beginning in the same part of the page ends nothing.
            if (depth > depthAround) {
                endPartsInside(depth - 1);
            }
        }

        private void inside(COSStream part, Drawing drawing) throws IOException {
            int before = depthAround;
            depthAround = depth;
            drawn(part, drawing);
            endPartsInside(depthAround);
            depthAround = before;
        }

        private void endPartsInside(int outerDepth) {
            depth = outerDepth;
            if (hiddenDepth > depth) {
                hiddenDepth = 0;
            }
        }

        @Override
        public void drawImage(PDImage image) {
            Matrix place = getGraphicsState().getCurrentTransformationMatrix();
            List<Point2D> corners = cornersOfAPicture(place);
            COSDictionary layer =
                    image instanceof PDImageXObject named ? named.getCOSObject().getCOSDictionary(COSName.OC) : null;
            if (isOpaque() && isShown(layer) && PaintedPath.isSeen(corners, seen(), near)) {
                images.add(placeOf(corners));
            }
        }

        @Override
        public void appendRectangle(Point2D p0, Point2D p1, Point2D p2, Point2D p3) {
            path.rectangle(p0, p1, p2, p3);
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
            return path.current();
        }

        @Override
        public void closePath() {
            path.close();
        }

        @Override
        public void endPath() {
            // A path may cut off what is drawn after it, but not itself.
            if (cutsOff && path.current() != null) {
                cutTo(path.bounds());
            }
            cutsOff = false;
            path.clear();
        }

        private AffineTransform matrix() {
            return getGraphicsState().getCurrentTransformationMatrix().createAffineTransform();
        }

        private void cutTo(Rectangle2D place) {
            if (getGraphicsStackSize() <= MOST_STATES_THAT_CUT) {
                getGraphicsState().intersectClippingPath(new GeneralPath(place));
                // Asked for at once: until then the library keeps every path that cuts, one list for each state.
                getGraphicsState().getCurrentClippingPath();
            }
        }

        @Override
        public void strokePath() {
            endPath();
        }

        @Override
        public void fillPath(int windingRule) {
            if (isOpaque() && hiddenDepth == 0) {
                List<List<Point2D>> filled = path.filledRectangles(windingRule, seen(), matrix());
                PdfColour colour = filled.isEmpty() ? null : colour();
                for (List<Point2D> corners : filled) {
                    filledRectangles.add(new PdfFilledRectangle(placeOf(corners), colour));
                }
            }
            endPath();
        }

        @Override
        public void fillAndStrokePath(int windingRule) {
            fillPath(windingRule);
        }

        @Override
        public void clip(int windingRule) {
            cutsOff = true;
        }

        @Override
        public void shadingFill(COSName shadingName) {
            // A smooth change of colours is not a mark.
        }

        @Override
        public void beginText() {
            cuttingLetters = null;
        }

        // What is drawn after the letters is seen only through them, by the frame of all of them.
        @Override
        public void endText() {
            if (cuttingLetters != null) {
                cutTo(cuttingLetters);
            }
            cuttingLetters = null;
        }

        @Override
        protected void showFontGlyph(Matrix place, PDFont font, int code, Vector width) {
            if (getGraphicsState().getTextState().getRenderingMode().isClip()) {
                Rectangle2D letter = place.createAffineTransform()
                        .createTransformedShape(outlineOf(font, code, width))
                        .getBounds2D();
                cuttingLetters = cuttingLetters == null ? letter : cuttingLetters.createUnion(letter);
            }
        }

        @Override
        protected void showType3Glyph(Matrix place, PDType3Font font, int code, Vector width) {
            // The text is read by PageText; the letters of such a font are pictures and would be taken for them here.
        }

        // One font may paint a letter a hundred thousand times.
        private Rectangle2D outlineOf(PDFont font, int code, Vector width) {
            return outlines.computeIfAbsent(font.getCOSObject(), said -> new HashMap<>())
                    .computeIfAbsent(code, letter -> readOutline(font, letter, width));
        }

        // A letter that cannot be read is taken for its whole place on the line.
        private static Rectangle2D readOutline(PDFont font, int code, Vector width) {
            try {
                return font.getFontMatrix()
                        .createAffineTransform()
                        .createTransformedShape(((PDVectorFont) font).getNormalizedPath(code))
                        .getBounds2D();
            } catch (IOException | RuntimeException e) {
                return new Rectangle2D.Double(0, LOWEST_OF_A_LINE, width.getX(), 1 - LOWEST_OF_A_LINE);
            }
        }

        private boolean isOpaque() {
            return getGraphicsState().getNonStrokeAlphaConstant() > 0;
        }

        // By the frame of what is left of the page: a place is told whole when any part of it may be seen.
        private Rectangle2D seen() {
            return getGraphicsState().getCurrentClippingPath().getBounds2D();
        }

        private PdfRect placeOf(List<Point2D> corners) {
            return frameOf(corners.get(0), corners.get(2)).with(frameOf(corners.get(1), corners.get(3)));
        }

        private PdfRect frameOf(Point2D one, Point2D other) {
            return frame.between(one.getX(), one.getY(), other.getX(), other.getY());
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
