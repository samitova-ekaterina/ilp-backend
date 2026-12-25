package io.github.samitovaekaterina.ilp.materials.pdf;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSDocument;
import org.apache.pdfbox.cos.COSInputStream;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.cos.COSObjectKey;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.cos.ICOSParser;
import org.apache.pdfbox.filter.DecodeOptions;
import org.apache.pdfbox.filter.FilterFactory;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.io.RandomAccessRead;
import org.apache.pdfbox.io.RandomAccessStreamCache;
import org.apache.pdfbox.io.RandomAccessStreamCache.StreamCacheCreateFunction;
import org.apache.pdfbox.pdfparser.PDFParser;
import org.apache.pdfbox.pdfparser.XrefTrailerResolver;
import org.apache.pdfbox.pdmodel.PDDocument;

/** Reads the structure of a PDF and refuses a file that would fill the memory of the server. */
class MeasuringParser extends PDFParser {

    /** The most unpacked bytes of a page and the most memory for the objects of a file. */
    record Limits(int bytes, int memory) {

        // A small file may unpack into gigabytes or name millions of empty lists.
        static final Limits USUAL = new Limits(50_000_000, 100_000_000);
    }

    // About how many bytes the library takes for a list, a dictionary, a text or a place of an object in the file.
    private static final int MEMORY_OF_AN_OBJECT = 100;

    private static final int MEMORY_OF_A_NUMBER = 30;

    // Any other sign may take a place in a list, and a space may stand in a text.
    private static final int MEMORY_OF_A_SIGN = 4;

    // A table of the places of objects has a few columns, and pictures are not opened.
    private static final int LONGEST_ROW = 100_000;

    private static final int MOST_BITS = 16;

    private static final int MOST_COLOURS = 32;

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

    private final Opened opened;

    private final BooleanSupplier timeIsLeft;

    MeasuringParser(
            RandomAccessRead source, StreamCacheCreateFunction workingData, Limits limits, BooleanSupplier timeIsLeft)
            throws IOException {
        // The document that the library makes here stays empty: another one takes its place.
        super(source, "", null, null, IOUtils.createMemoryOnlyStreamCache());
        this.timeIsLeft = timeIsLeft;
        opened = new Opened(limits);
        RandomAccessStreamCache cache = workingData.create();
        document = new MeasuredDocument(this, cache, opened);
        xrefTrailerResolver = new MeasuredTable(opened);
    }

    @Override
    protected COSBase parseDirObject() throws IOException {
        COSBase object = super.parseDirObject();
        opened.objects(object instanceof COSNumber ? MEMORY_OF_A_NUMBER : MEMORY_OF_AN_OBJECT);
        return object;
    }

    // A certificate locks a file as a password does, and the server has no classes to open it.
    @Override
    protected void prepareDecryption() throws IOException {
        try {
            super.prepareDecryption();
        } catch (NoClassDefFoundError e) {
            throw new PasswordProtectedPdfException();
        }
    }

    // For a part without its end the library goes through the whole rest of the file.
    @Override
    protected COSStream parseCOSStream(COSDictionary dictionary) throws IOException {
        PdfBoxReader.requireTime(timeIsLeft);
        return super.parseCOSStream(dictionary);
    }

    // Such a part may hide its kind, so what is opened in between counts as objects.
    @Override
    protected COSBase parseObjectStreamObject(long number, COSObjectKey key) throws IOException {
        boolean before = opened.areObjects;
        opened.areObjects = true;
        try {
            return super.parseObjectStreamObject(number, key);
        } finally {
            opened.areObjects = before;
        }
    }

    // The names of a dictionary are not read as objects.
    @Override
    protected COSName parseCOSName() throws IOException {
        opened.objects(MEMORY_OF_AN_OBJECT);
        return super.parseCOSName();
    }

    /** Begins to count anew what the library opens for a page with these orders. */
    static void startPage(PDDocument document, List<COSStream> orders) throws IOException {
        forgetNames();
        Opened opened = ((MeasuredDocument) document.getDocument()).opened;
        opened.bytesOfThePage = 0;
        opened.bytesOfOrders = 0;
        opened.memoryOfOrders = 0;
        for (COSStream part : orders) {
            if (!isPackedAsOrders(part)) {
                throw new UnreadablePdfException("the orders of a page are not packed as orders");
            }
            startOrders(part);
        }
    }

    /** Lets go of the names of files, which the library would keep until the server stops. Its own names stay. */
    @SuppressWarnings({"deprecation", "java:S1874"})
    static void forgetNames() {
        COSName.clearResources();
    }

    /** Counts the orders of a part that is drawn. */
    static void startOrders(COSStream part) throws IOException {
        // The library reads the orders one by one, but a list of any length belongs to one of them.
        if (part instanceof MeasuredPart measured) {
            measured.opened.startOrders(measured.measure());
        }
    }

    /** Forgets the orders of a part that is drawn to its end. */
    static void endOrders(COSStream part) throws IOException {
        if (part instanceof MeasuredPart measured) {
            measured.opened.memoryOfOrders -= measured.measure().memory();
        }
    }

    /** Tells whether the part may hold orders. A part that is packed as a picture holds none. */
    static boolean isPackedAsOrders(COSStream part) {
        return packingsOf(part).stream().allMatch(packing -> packing != null && PACKINGS.contains(packing));
    }

    private static void requireWithin(long amount, long most) {
        if (amount > most) {
            throw new UnreadablePdfException("it is too large in memory");
        }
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

    /** What the library has opened so far. */
    private static final class Opened {

        private final Limits limits;

        private long memoryOfObjects;

        private long memoryOfOrders;

        private long bytesOfOrders;

        private long bytesOfThePage;

        private boolean areObjects;

        Opened(Limits limits) {
            this.limits = limits;
        }

        void objects(long memory) {
            memoryOfObjects += memory;
            requireWithin(memoryOfObjects, limits.memory());
        }

        // A part drawn many times counts each time, for it is read anew.
        void startOrders(Measured part) {
            bytesOfOrders += part.size();
            requireWithin(bytesOfOrders, limits.bytes());
            memoryOfOrders += part.memory();
            requireWithin(memoryOfOrders, limits.memory());
        }

        // Mostly fonts, which stay in the memory, and the parts that are drawn.
        void part(Measured part, boolean holdsObjects) {
            bytesOfThePage += part.size();
            requireWithin(bytesOfThePage, limits.bytes());
            if (holdsObjects || areObjects) {
                objects(part.memory());
            }
        }
    }

    /** Counts the places of the objects, for a small file may name the places of millions. */
    private static final class MeasuredTable extends XrefTrailerResolver {

        private final Opened opened;

        MeasuredTable(Opened opened) {
            this.opened = opened;
        }

        @Override
        public void setXRef(COSObjectKey key, long place) {
            opened.objects(MEMORY_OF_AN_OBJECT);
            super.setXRef(key, place);
        }
    }

    /** Gives the library parts that are measured before they are opened. */
    private static final class MeasuredDocument extends COSDocument {

        private final ICOSParser parser;

        private final RandomAccessStreamCache cache;

        private final Opened opened;

        MeasuredDocument(ICOSParser parser, RandomAccessStreamCache cache, Opened opened) {
            super(() -> cache, parser);
            this.parser = parser;
            this.cache = cache;
            this.opened = opened;
        }

        @Override
        public COSStream createCOSStream(COSDictionary dictionary, long start, long length) throws IOException {
            return new MeasuredPart(dictionary, cache, parser, start, length, opened);
        }
    }

    /** A part of the file that is unpacked by steps and counted before the library keeps it in memory. */
    private static final class MeasuredPart extends COSStream {

        private final Opened opened;

        private Measured measured;

        MeasuredPart(
                COSDictionary told,
                RandomAccessStreamCache cache,
                ICOSParser parser,
                long start,
                long length,
                Opened opened)
                throws IOException {
            // The part closes the view of its bytes together with itself.
            super(cache, parser.createRandomAccessReadView(start, length));
            this.opened = opened;
            told.forEach(this::setItem);
        }

        @Override
        public COSInputStream createInputStream(DecodeOptions options) throws IOException {
            count();
            return super.createInputStream(options);
        }

        @Override
        public RandomAccessRead createView() throws IOException {
            count();
            return super.createView();
        }

        private void count() throws IOException {
            opened.part(measure(), COSName.OBJ_STM.equals(getCOSName(COSName.TYPE)));
        }

        Measured measure() throws IOException {
            if (measured == null) {
                if (!isPackedAsOrders(this)) {
                    throw new IOException("A part that is no picture is packed as one");
                }
                requireShortRows(getDictionaryObject(COSName.DECODE_PARMS));
                requireShortRows(getDictionaryObject(COSName.DP));
                measured = unpacked();
            }
            return measured;
        }

        // A row of a table takes its whole place in the memory before the first byte of it is read.
        private static void requireShortRows(COSBase told) {
            if (told instanceof COSArray steps) {
                for (int step = 0; step < steps.size(); step++) {
                    requireShortRows(steps.getObject(step));
                }
            } else if (told instanceof COSDictionary step) {
                requireBetweenZeroAnd(LONGEST_ROW, step.getInt(COSName.COLUMNS, 1));
                requireBetweenZeroAnd(MOST_BITS, step.getInt(COSName.BITS_PER_COMPONENT, MOST_BITS));
                requireBetweenZeroAnd(MOST_COLOURS, step.getInt(COSName.COLORS, 1));
            }
        }

        private static void requireBetweenZeroAnd(int most, int number) {
            if (number < 0 || number > most) {
                throw new UnreadablePdfException("a table has a row that cannot be");
            }
        }

        private Measured unpacked() throws IOException {
            List<COSName> packings = packingsOf(this);
            if (packings.isEmpty()) {
                try (InputStream plain = createRawInputStream();
                        Contents whole = new Contents(0, opened.limits.bytes(), true)) {
                    plain.transferTo(whole);
                    return new Measured(whole.size, whole.memory);
                }
            }
            // Every step counts, not only the last: the library goes through all of them each time.
            Measured measured = new Measured(0, 0);
            byte[] left = {};
            for (int step = 0; step < packings.size(); step++) {
                try (InputStream packed = step == 0 ? createRawInputStream() : new ByteArrayInputStream(left);
                        Contents next =
                                new Contents(measured.size(), opened.limits.bytes(), step == packings.size() - 1)) {
                    FilterFactory.INSTANCE.getFilter(packings.get(step)).decode(packed, next, this, step);
                    measured = new Measured(next.size, next.memory);
                    left = next.kept.toByteArray();
                }
            }
            return measured;
        }
    }

    /** What a part takes when it is unpacked: its bytes and about how much memory for its objects. */
    private record Measured(long size, long memory) {}

    /** Counts unpacked bytes, those of the earlier steps too, and the memory for the objects that they name. */
    private static final class Contents extends OutputStream {

        private final ByteArrayOutputStream kept = new ByteArrayOutputStream();

        private final int most;

        private final boolean isLast;

        private long size;

        private long memory;

        private boolean isInANumber;

        private boolean hasAPoint;

        Contents(long sizeOfTheEarlierSteps, int most, boolean isLast) {
            this.size = sizeOfTheEarlierSteps;
            this.most = most;
            this.isLast = isLast;
        }

        @Override
        public void write(int next) {
            write(new byte[] {(byte) next}, 0, 1);
        }

        @Override
        public void write(byte[] part, int from, int length) {
            size += length;
            requireWithin(size, most);
            if (isLast) {
                for (int place = from; place < from + length; place++) {
                    memory += memoryOf((char) part[place]);
                }
            } else {
                kept.write(part, from, length);
            }
        }

        // Rather too much than too little: a sign in a text counts as if it began an object.
        private int memoryOf(char sign) {
            boolean isAPoint = sign == '.';
            boolean isOfANumber = isAPoint || sign == '-' || sign == '+' || sign >= '0' && sign <= '9';
            boolean beginsANumber =
                    isOfANumber && (!isInANumber || isAPoint && hasAPoint || sign == '+' || sign == '-');
            hasAPoint = isAPoint || isOfANumber && hasAPoint && isInANumber;
            isInANumber = isOfANumber;
            if (beginsANumber) {
                return MEMORY_OF_A_NUMBER;
            }
            return switch (sign) {
                case '[', '<', '(', '/', 'R' -> MEMORY_OF_AN_OBJECT;
                case ' ', '\n', '\r', '\t', '\0', '\f' -> 1;
                default -> MEMORY_OF_A_SIGN;
            };
        }
    }
}
