package io.github.samitovaekaterina.ilp.materials.pdf;

import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.DoubleSummaryStatistics;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.filter.FilterFactory;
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
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDTransparencyGroup;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.action.PDURIDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

/** Reads PDF files with the library PDFBox and is the only class that knows it. */
@Component
public class PdfBoxReader implements PdfReader {

    // Spaces of any kind and control characters, such as a tab; a character without a width does not end a word.
    // A space before an accent belongs to the accent: some files name an accent of its own this way.
    private static final Pattern BETWEEN_WORDS = Pattern.compile("[\\p{IsWhite_Space}\\p{Cc}]+(?!\\p{M})");

    private static final Pattern INVISIBLE = Pattern.compile("[\\p{IsWhite_Space}\\p{Cf}\\p{Cc}]*");

    // One sign for two or three letters, such as "fi"; other signs keep the form the file gives them.
    private static final Pattern LIGATURE = Pattern.compile("[\\uFB00-\\uFB06]");

    private static final Pattern WITH_A_SCHEME = Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*:");

    private static final Pattern QUERY = Pattern.compile("[?#].*", Pattern.DOTALL);

    private static final Pattern FORBIDDEN_IN_AN_ADDRESS =
            Pattern.compile("[^A-Za-z0-9\\-._~:/?#\\[\\]@!$&'()*+,;=%]+");

    private static final Pattern MARK_OF_A_PART_OF_THE_FONT = Pattern.compile("^[A-Z]{6}\\+");

    private static final Pattern BOLD_NAME = Pattern.compile("(?i)bold");

    // Weights that are whole words of the name, whatever their case: "Academic" and "Blackadder" are not such names.
    private static final Pattern HEAVY_WORD =
            Pattern.compile("(?i)(?:extra|ultra|semi)?(?:black|heavy|demi)(?:italic|oblique|cond|condensed)?");

    // Lighter than the usual weight, though the name holds a word of a heavy one.
    private static final Pattern LIGHT_NAME = Pattern.compile("(?i)demi[ -]?light");

    // Between the words of a name: signs, digits and a capital letter after a small one or before the next word.
    private static final Pattern BETWEEN_WORDS_OF_A_NAME =
            Pattern.compile("[^\\p{L}]+|(?<=\\p{Ll})(?=\\p{Lu})|(?<=\\p{Lu})(?=\\p{Lu}\\p{Ll})");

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

    // Beyond them a gap is told as a filled rectangle: a page of a textbook needs a thousandth of them.
    private static final long MOST_POINTS_IN_SEARCH_OF_GAPS = 25_000_000;

    // A program puts a few tens of them into each other; what is cut deeper is told as if it were seen.
    private static final int MOST_STATES_THAT_CUT = 1_000;

    // The figures of one path with the rectangles told already: each takes a place in the memory.
    private static final int MOST_FIGURES_AT_ONCE = 200_000;

    // A page full of links has a tenth of them; one long address may be named by a thousand links.
    private static final int MOST_CHARACTERS_OF_ADDRESSES = 1_000_000;

    // A sheet of a kilometre; a larger unit is a mistake of the file.
    private static final float LARGEST_UNIT = 1_000;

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

    private final Path workingFolder;

    /** Keeps the working data of the library in the given folder. The data may hold whole pages of a file. */
    public PdfBoxReader(@Value("${ilp.materials.upload.working-folder}") String workingFolder) {
        this.workingFolder = Path.of(workingFolder);
    }

    @Override
    public PdfInspection inspect(Path file, int mostPages) {
        return withDocument(file, (document, pages) -> {
            boolean hasText = false;
            // A file with more pages is refused for their number: what stands on them is not even looked at.
            boolean isSearched = pages.size() <= mostPages;
            for (int number = 1; isSearched && number <= pages.size() && !hasText; number++) {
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

    private <T> T withDocument(Path file, Reading<T> reading) {
        // The file is opened here: on some damaged files the library fails without closing what it has opened.
        try (RandomAccessRead source = opened(file)) {
            return withDocument(source, reading);
        } catch (IOException e) {
            throw new UncheckedIOException("The PDF cannot be closed", e);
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

    private <T> T withDocument(RandomAccessRead source, Reading<T> reading) {
        try (PDDocument document = Loader.loadPDF(source, this::workingData)) {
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
                linksOf(document, page, frame),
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

    private static List<PdfLink> linksOf(PDDocument document, PDPage page, PageFrame frame) throws IOException {
        PDURIDictionary common = document.getDocumentCatalog().getURI();
        String base = common == null || common.getBase() == null ? "" : withoutZeroCharacters(common.getBase());
        PageWork work = new PageWork();
        List<PdfLink> links = new ArrayList<>();
        for (PDAnnotation annotation : page.getAnnotations()) {
            PDRectangle place = annotation.getRectangle();
            if (place != null
                    && annotation instanceof PDAnnotationLink link
                    && link.getAction() instanceof PDActionURI action
                    && action.getURI() != null) {
                String named = withoutZeroCharacters(action.getURI());
                work.address(base.length() + named.length());
                String address = wholeAddress(base, named);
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

    // A file may name the common beginning of its addresses once; an address with a scheme of its own is whole already.
    private static String wholeAddress(String base, String address) {
        if (base.isEmpty()
                || !isVisible(address)
                || WITH_A_SCHEME.matcher(address).lookingAt()) {
            return address;
        }
        if (address.startsWith("?")) {
            // The library of Java would leave out the last part of the beginning here, against the rule of addresses.
            return withoutForbiddenCharacters(QUERY.matcher(base).replaceFirst("") + address);
        }
        try {
            return URI.create(withoutForbiddenCharacters(base))
                    .resolve(withoutForbiddenCharacters(address))
                    .toString();
        } catch (IllegalArgumentException e) {
            return address;
        }
    }

    // A space or a letter of another alphabet written as it is: an address has codes for them.
    private static String withoutForbiddenCharacters(String address) {
        return FORBIDDEN_IN_AN_ADDRESS
                .matcher(address)
                .replaceAll(found -> UriUtils.encode(found.group(), StandardCharsets.UTF_8));
    }

    // The database accepts this character neither in a text nor in JSON.
    private static String withoutZeroCharacters(String text) {
        return text.replace("\u0000", "");
    }

    private static boolean isVisible(String text) {
        return !INVISIBLE.matcher(text).matches();
    }

    /** Says that the server has no place for the working data of the library. */
    private static final class WorkingDataException extends UncheckedIOException {

        WorkingDataException(IOException cause) {
            super("The working data of a PDF has no place on the disk", cause);
        }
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

        float points(double units) {
            return (float) (unit * units);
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

        // The same part may be drawn many times, and each time it is unpacked and read anew.
        private final Map<COSStream, Long> sizes = new IdentityHashMap<>();

        private long bytes;

        private int orders;

        private long letters;

        private long addresses;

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

        void letter(String text) {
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

        void address(int length) {
            addresses += length;
            requireWithin(addresses, MOST_CHARACTERS_OF_ADDRESSES);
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

        private final List<Piece> pieces = new ArrayList<>();

        // Looked at once for a font: a name may be as long as the whole file.
        private final Map<PDFont, NamedStyle> styles = new IdentityHashMap<>();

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

        // Counted before the library joins the texts of a line.
        @Override
        public void beginMarkedContentSequence(COSName kind, COSDictionary properties) {
            String text = properties == null ? null : properties.getString(COSName.ACTUAL_TEXT);
            if (text != null) {
                work.textInsteadOfSigns(text);
            }
            super.beginMarkedContentSequence(kind, properties);
        }

        @Override
        protected void processTextPosition(TextPosition letter) {
            work.letter(letter.getUnicode());
            fonts.put(letter, fontOf(letter));
            super.processTextPosition(letter);
        }

        // A text the file gives instead of its signs comes whole with the first of them, and the others bring none,
        // also when the library sees a gap between them. So the words are made when the whole line is there.
        @Override
        protected void writeString(String text, List<TextPosition> letters) {
            for (int number = 0; number < letters.size(); number++) {
                TextPosition letter = letters.get(number);
                String written = withoutZeroCharacters(letter.getUnicode());
                if (written.isEmpty() && !pieces.isEmpty()) {
                    pieces.getLast().signs().add(letter);
                } else {
                    pieces.add(new Piece(written, number == 0, new ArrayList<>(List.of(letter))));
                }
            }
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

        // The characters are spread over the signs evenly: which sign stands for which of them the file does not say.
        private void addPart(List<Sign> word, Piece piece, int start, int end) {
            List<TextPosition> signs = piece.signs();
            double signsOfACharacter =
                    (double) signs.size() / Math.max(1, piece.text().length());
            double from = start * signsOfACharacter;
            double to = piece.text().isEmpty() ? signs.size() : end * signsOfACharacter;
            String left = piece.text().substring(start, end);
            for (int number = (int) from; number < to; number++) {
                TextPosition letter = signs.get(number);
                PdfRect place = placeOf(letter, Math.max(0, from - number), Math.min(1, to - number));
                word.add(new Sign(left, place, fonts.get(letter)));
                left = "";
            }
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
            if (isVisible(clean)) {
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
            NamedStyle named = styles.computeIfAbsent(font, NamedStyle::of);
            RenderingMode mode = getGraphicsState().getTextState().getRenderingMode();
            Baseline baseline = new Baseline(letter.getTextMatrix());
            boolean bold = named.bold()
                    || told != null && (told.isForceBold() || told.getFontWeight() >= BOLD_WEIGHT)
                    || mode.isFill() && mode.isStroke();
            boolean italic = named.italic()
                    || told != null && (told.isItalic() || told.getItalicAngle() != 0)
                    || baseline.lean() > LEAN_OF_ITALIC;
            return new PdfFont(bold, italic, Math.round(frame.points(baseline.size()) * 10) / 10f);
        }
    }

    /** A text and the signs painted for it, several when the file gives a text instead of them. */
    private record Piece(String text, boolean startsAWord, List<TextPosition> signs) {}

    /** What the name of a font tells about its look. */
    private record NamedStyle(boolean bold, boolean italic) {

        static NamedStyle of(PDFont font) {
            String name = font.getName() == null
                    ? ""
                    : MARK_OF_A_PART_OF_THE_FONT.matcher(font.getName()).replaceFirst("");
            boolean heavy = !LIGHT_NAME.matcher(name).find()
                    && BETWEEN_WORDS_OF_A_NAME
                            .splitAsStream(name)
                            .anyMatch(word -> HEAVY_WORD.matcher(word).matches());
            return new NamedStyle(
                    heavy || BOLD_NAME.matcher(name).find(),
                    ITALIC_NAME.matcher(name).find());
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

    /** One figure of a path: its points in the order they are drawn. */
    private static final class Figure {

        private final List<Point2D> points = new ArrayList<>();

        // Drawn with the order for a rectangle: it stays one also when it is turned.
        private final boolean namedARectangle;

        private boolean straight = true;

        Figure(boolean namedARectangle, Point2D... points) {
            this.namedARectangle = namedARectangle;
            this.points.addAll(List.of(points));
        }

        /** Gives the four corners when the figure is a rectangle, and otherwise nothing. */
        List<Point2D> cornersOfARectangle() {
            List<Point2D> corners = new ArrayList<>();
            for (Point2D point : points) {
                if (corners.isEmpty() || corners.getLast().distance(point) > SAME_POINT) {
                    corners.add(point);
                }
            }
            if (corners.size() == CORNERS + 1 && corners.getFirst().distance(corners.getLast()) <= SAME_POINT) {
                corners.removeLast();
            }
            boolean isRectangle = straight
                    && corners.size() == CORNERS
                    && (namedARectangle || goesAcrossFirst(corners) || goesUpFirst(corners));
            return isRectangle ? corners : List.of();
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
    }

    /** Finds the pictures and the filled rectangles of one page that are seen on it. */
    private static final class PageDrawings extends PDFGraphicsStreamEngine {

        private final PageFrame frame;

        private final List<PdfRect> images = new ArrayList<>();

        private final List<PdfFilledRectangle> filledRectangles = new ArrayList<>();

        private final Path2D.Double path = new Path2D.Double();

        private final List<Figure> figures = new ArrayList<>();

        private boolean cutsOff;

        private long pointsLeftToCompare = MOST_POINTS_IN_SEARCH_OF_GAPS;

        PageDrawings(PDPage page, PageFrame frame) {
            super(page);
            this.frame = frame;
        }

        @Override
        public void showTransparencyGroup(PDTransparencyGroup group) throws IOException {
            // Inside a group the opacity is counted anew: what the whole group has is known only here.
            if (isOpaque() && PageWork.isPackedAsOrders(group.getCOSObject())) {
                super.showTransparencyGroup(group);
            }
        }

        @Override
        public void showForm(PDFormXObject form) throws IOException {
            if (PageWork.isPackedAsOrders(form.getCOSObject())) {
                super.showForm(form);
            }
        }

        @Override
        public void drawImage(PDImage image) {
            Matrix place = getGraphicsState().getCurrentTransformationMatrix();
            List<Point2D> corners = List.of(
                    place.transformPoint(0, 0),
                    place.transformPoint(1, 0),
                    place.transformPoint(1, 1),
                    place.transformPoint(0, 1));
            if (isOpaque() && isOnTheSeenPart(corners)) {
                images.add(placeOf(corners));
            }
        }

        @Override
        public void appendRectangle(Point2D p0, Point2D p1, Point2D p2, Point2D p3) {
            add(new Figure(true, p0, p1, p2, p3));
            path.moveTo(p0.getX(), p0.getY());
            path.lineTo(p1.getX(), p1.getY());
            path.lineTo(p2.getX(), p2.getY());
            path.lineTo(p3.getX(), p3.getY());
            path.closePath();
        }

        @Override
        public void moveTo(float x, float y) {
            add(new Figure(false, new Point2D.Double(x, y)));
            path.moveTo(x, y);
        }

        @Override
        public void lineTo(float x, float y) {
            continuedFigure().points.add(new Point2D.Double(x, y));
            path.lineTo(x, y);
        }

        @Override
        public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {
            Figure figure = continuedFigure();
            figure.straight = false;
            figure.points.add(new Point2D.Double(x3, y3));
            path.curveTo(x1, y1, x2, y2, x3, y3);
        }

        private void add(Figure figure) {
            figures.add(figure);
            // A figure that is not told is forgotten with its path: a map may have any number of them.
            PageWork.requireWithin(figures.size() + filledRectangles.size(), MOST_FIGURES_AT_ONCE);
        }

        // A line after a whole rectangle starts a new figure from the corner where the rectangle began.
        private Figure continuedFigure() {
            if (figures.getLast().namedARectangle) {
                add(new Figure(false, path.getCurrentPoint()));
            }
            return figures.getLast();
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
            // A path may cut off what is drawn after it, but not itself.
            if (cutsOff && path.getCurrentPoint() != null && getGraphicsStackSize() <= MOST_STATES_THAT_CUT) {
                getGraphicsState().intersectClippingPath(new GeneralPath(path.getBounds2D()));
                // Asked for at once: until then the library keeps every path that cuts, one list for each state.
                getGraphicsState().getCurrentClippingPath();
            }
            cutsOff = false;
            path.reset();
            figures.clear();
        }

        @Override
        public void strokePath() {
            endPath();
        }

        @Override
        public void fillPath(int windingRule) {
            path.setWindingRule(windingRule);
            if (isOpaque()) {
                int points = figures.stream()
                        .mapToInt(figure -> figure.points.size())
                        .sum();
                figures.stream()
                        .map(Figure::cornersOfARectangle)
                        .filter(corners -> !corners.isEmpty() && isOnTheSeenPart(corners) && !isAGap(corners, points))
                        .forEach(corners -> filledRectangles.add(new PdfFilledRectangle(placeOf(corners), colour())));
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
        protected void showText(byte[] string) {
            // The text is read by PageText; the letters of some fonts are pictures and would be taken for them here.
        }

        private boolean isOpaque() {
            return getGraphicsState().getNonStrokeAlphaConstant() > 0;
        }

        // By the frame of what is left of the page: a place is told whole when any part of it may be seen.
        private boolean isOnTheSeenPart(List<Point2D> corners) {
            Rectangle2D seen = getGraphicsState().getCurrentClippingPath().getBounds2D();
            DoubleSummaryStatistics across =
                    corners.stream().mapToDouble(Point2D::getX).summaryStatistics();
            DoubleSummaryStatistics up =
                    corners.stream().mapToDouble(Point2D::getY).summaryStatistics();
            return Math.min(across.getMax(), seen.getMaxX()) - Math.max(across.getMin(), seen.getMinX()) > SAME_POINT
                    && Math.min(up.getMax(), seen.getMaxY()) - Math.max(up.getMin(), seen.getMinY()) > SAME_POINT;
        }

        // A rectangle inside another one may be what the filling leaves empty. Looked for just inside its border, at
        // the corners and the middles of the sides: in its middle there may be a third one.
        private boolean isAGap(List<Point2D> corners, int points) {
            if (figures.size() == 1 || pointsLeftToCompare < 0) {
                return false;
            }
            pointsLeftToCompare -= points;
            Point2D middle = between(corners.get(0), corners.get(2), 0.5);
            for (int number = 0; number < CORNERS; number++) {
                Point2D corner = corners.get(number);
                Point2D middleOfASide = between(corner, corners.get((number + 1) % CORNERS), 0.5);
                if (isFilledBeside(corner, middle) || isFilledBeside(middleOfASide, middle)) {
                    return false;
                }
            }
            return true;
        }

        private boolean isFilledBeside(Point2D point, Point2D middle) {
            return path.contains(between(point, middle, Math.min(1, SAME_POINT / point.distance(middle))));
        }

        private static Point2D between(Point2D from, Point2D to, double share) {
            return new Point2D.Double(
                    from.getX() + (to.getX() - from.getX()) * share, from.getY() + (to.getY() - from.getY()) * share);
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
