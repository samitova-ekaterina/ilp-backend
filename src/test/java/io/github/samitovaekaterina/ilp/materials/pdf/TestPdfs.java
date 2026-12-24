package io.github.samitovaekaterina.ilp.materials.pdf;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDFontDescriptor;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.PDType3Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.pagenavigation.PDThreadBead;
import org.apache.pdfbox.util.Matrix;

/** Builds PDF files whose text, fonts and drawings are known in advance. */
public final class TestPdfs {

    /** The page of every file built here, in points. */
    public static final PDRectangle PAGE = new PDRectangle(400, 600);

    private TestPdfs() {}

    /** Puts something on a page. */
    @FunctionalInterface
    public interface Drawing {
        void on(PDDocument document, PDPage page, PDPageContentStream content) throws IOException;
    }

    /** Changes the document before it is saved. */
    @FunctionalInterface
    public interface Change {
        void of(PDDocument document) throws IOException;
    }

    public static PDType1Font font(FontName name) {
        return new PDType1Font(name);
    }

    public static Drawing nothing() {
        return (document, page, content) -> {};
    }

    /** A text whose baseline starts at the point, counted from the lower left corner as PDF does. */
    public static Drawing text(String text, FontName font, float size, float x, float y) {
        return (document, page, content) -> {
            content.beginText();
            content.setFont(font(font), size);
            content.newLineAtOffset(x, y);
            content.showText(text);
            content.endText();
        };
    }

    public static Drawing text(String text) {
        return text(text, FontName.HELVETICA, 12, 50, 500);
    }

    public static Drawing link(String address, PDRectangle place) {
        return (document, page, content) -> {
            PDActionURI action = new PDActionURI();
            action.setURI(address);
            PDAnnotationLink link = new PDAnnotationLink();
            link.setAction(action);
            link.setRectangle(place);
            page.getAnnotations().add(link);
        };
    }

    public static Drawing image(float x, float y, float width, float height) {
        return (document, page, content) -> content.drawImage(picture(document), x, y, width, height);
    }

    public static PDImageXObject picture(PDDocument document) throws IOException {
        return LosslessFactory.createFromImage(document, new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB));
    }

    /** A font of the page in which the code of the letter Z means the given text, as the file itself says. */
    public static PDType1Font fontWhereZMeans(PDDocument document, String meaning) throws IOException {
        StringBuilder hexadecimal = new StringBuilder();
        for (byte part : meaning.getBytes(StandardCharsets.UTF_16BE)) {
            hexadecimal.append("%02X".formatted(part));
        }
        String map = """
                /CIDInit /ProcSet findresource begin
                12 dict begin
                begincmap
                /CMapName /Test def
                1 begincodespacerange
                <00> <FF>
                endcodespacerange
                1 beginbfchar
                <5A> <%s>
                endbfchar
                endcmap
                end
                end
                """.formatted(hexadecimal);
        PDStream stream = new PDStream(document);
        try (OutputStream bytes = stream.createOutputStream()) {
            bytes.write(map.getBytes(StandardCharsets.US_ASCII));
        }
        PDType1Font font = font(FontName.HELVETICA);
        font.getCOSObject().setItem(COSName.TO_UNICODE, stream);
        return font;
    }

    /** Saves a file with one page for each drawing. */
    public static Path pdf(Path folder, Drawing... pages) {
        return changedPdf(folder, document -> {}, pages);
    }

    /** Saves a file with one page for each drawing after the change. */
    public static Path changedPdf(Path folder, Change change, Drawing... pages) {
        try (PDDocument document = new PDDocument()) {
            for (Drawing drawing : pages) {
                PDPage page = new PDPage(PAGE);
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    drawing.on(document, page, content);
                }
            }
            change.of(document);
            Path file = Files.createTempFile(folder, "built", ".pdf");
            document.save(file.toFile());
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Protects the file. An empty password of the user lets everyone open it with the given rights. */
    public static Change protection(String userPassword, AccessPermission rights) {
        return document -> document.protect(new StandardProtectionPolicy("the owner knows", userPassword, rights));
    }

    public static Drawing[] pagesWithText(int count) {
        Drawing[] pages = new Drawing[count];
        for (int i = 0; i < count; i++) {
            pages[i] = text("Page " + (i + 1));
        }
        return pages;
    }

    /** Puts all of them on one page. */
    public static Drawing together(Drawing... drawings) {
        return (document, page, content) -> {
            for (Drawing drawing : drawings) {
                drawing.on(document, page, content);
            }
        };
    }

    /** Makes a part that is drawn apart from the page, with the font F for its letters. */
    static PDFormXObject form(PDDocument document, String orders) throws IOException {
        PDFormXObject form = new PDFormXObject(document);
        form.setBBox(new PDRectangle(600, 800));
        form.setResources(new PDResources());
        form.getResources().put(COSName.getPDFName("F"), new PDType1Font(FontName.HELVETICA));
        try (OutputStream content = form.getStream().createOutputStream()) {
            content.write(orders.getBytes(StandardCharsets.ISO_8859_1));
        }
        return form;
    }

    /** Writes the orders of a page as they stand in a file. */
    @SuppressWarnings("deprecation")
    public static Drawing orders(String orders) {
        return (document, page, content) -> content.appendRawCommands(orders + "\n");
    }

    public static void write(PDPageContentStream content, PDFont font, float size, Matrix place, String text)
            throws IOException {
        content.beginText();
        content.setFont(font, size);
        content.setTextMatrix(place);
        content.showText(text);
        content.endText();
    }

    /** A font that tells the widths of its letters, but the lines of none of them can be read. */
    static PDFont fontWithBrokenLines(PDDocument document) throws IOException {
        byte[] font;
        try (InputStream whole =
                PDFont.class.getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
            font = whole.readAllBytes();
        }
        ByteBuffer numbers = ByteBuffer.wrap(font);
        // The list of the tables: a name of four letters, a sum, the place of the table and its length.
        for (int entry = 12; entry < 12 + 16 * numbers.getShort(4); entry += 16) {
            if ("glyf".equals(new String(font, entry, 4, StandardCharsets.US_ASCII))) {
                int place = numbers.getInt(entry + 8);
                Arrays.fill(font, place, place + numbers.getInt(entry + 12), (byte) 0xFF);
            }
        }
        return PDType0Font.load(document, new ByteArrayInputStream(font), false);
    }

    /** The word "word" in a font with the name and the description. */
    public static Drawing textInAFont(String name, Consumer<PDFontDescriptor> description) {
        return (document, page, content) -> {
            PDType1Font font = font(FontName.HELVETICA);
            COSDictionary told = new COSDictionary();
            told.setItem(COSName.TYPE, COSName.FONT_DESC);
            PDFontDescriptor descriptor = new PDFontDescriptor(told);
            descriptor.setFontName(name);
            description.accept(descriptor);
            font.getCOSObject().setName(COSName.BASE_FONT, name);
            font.getCOSObject().setItem(COSName.FONT_DESC, descriptor);
            write(content, font, 12, Matrix.getTranslateInstance(50, 500), "word");
        };
    }

    /** The properties of a marked part of a text that names the text itself. */
    public static PDPropertyList actualText(String text) {
        COSDictionary properties = new COSDictionary();
        properties.setString(COSName.ACTUAL_TEXT, text);
        return PDPropertyList.create(properties);
    }

    /** A letter whose sign is drawn by the orders of a page: a filled rectangle and a picture. */
    public static Drawing signOfAFontMadeOfDrawings() {
        return (document, page, content) -> {
            PDResources resources = new PDResources();
            resources.put(COSName.getPDFName("Im"), picture(document));
            PDStream sign = new PDStream(document);
            try (OutputStream bytes = sign.createOutputStream()) {
                bytes.write("1000 0 d0 0 0 500 500 re f 500 0 0 500 0 0 cm /Im Do".getBytes(StandardCharsets.US_ASCII));
            }
            COSDictionary signs = new COSDictionary();
            signs.setItem(COSName.getPDFName("a"), sign);
            COSDictionary font = new COSDictionary();
            font.setItem(COSName.TYPE, COSName.FONT);
            font.setItem(COSName.SUBTYPE, COSName.TYPE3);
            font.setItem(COSName.FONT_BBOX, new PDRectangle(0, 0, 1000, 1000));
            font.setItem(COSName.FONT_MATRIX, numbers(0.001f, 0, 0, 0.001f, 0, 0));
            font.setItem(COSName.getPDFName("CharProcs"), signs);
            font.setItem(COSName.ENCODING, COSName.WIN_ANSI_ENCODING);
            font.setInt(COSName.FIRST_CHAR, 'a');
            font.setInt(COSName.LAST_CHAR, 'a');
            font.setItem(COSName.WIDTHS, numbers(1000));
            font.setItem(COSName.RESOURCES, resources);
            page.getResources().put(COSName.getPDFName("T3"), new PDType3Font(font));
            content.appendRawCommands("BT /T3 12 Tf 50 500 Td (a) Tj ET\n");
        };
    }

    /** Says that the lower half of the first page is read before its upper half. */
    public static void readTheLowerPartFirst(PDDocument document) {
        PDPage page = document.getPage(0);
        PDThreadBead lower = new PDThreadBead();
        lower.setRectangle(new PDRectangle(0, 0, PAGE.getWidth(), PAGE.getHeight() / 2));
        lower.setPage(page);
        PDThreadBead upper = new PDThreadBead();
        upper.setRectangle(new PDRectangle(0, PAGE.getHeight() / 2, PAGE.getWidth(), PAGE.getHeight() / 2));
        upper.setPage(page);
        page.setThreadBeads(List.of(lower, upper));
    }

    private static COSArray numbers(float... values) {
        COSArray array = new COSArray();
        array.setFloatArray(values);
        return array;
    }
}
