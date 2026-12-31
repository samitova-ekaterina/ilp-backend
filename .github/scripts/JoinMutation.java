import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.ls.DOMImplementationLS;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Joins the reports of the parts of the mutation tests into one and checks that the tests have detected at least 80 % of the
 * mutants of all the parts together. Started by the pipeline without a build: {@code java .github/scripts/JoinMutation.java}.
 * Tested by the job Pipeline steps: .github/tests/join-mutation.bats.
 */
public class JoinMutation {

    private static final int THRESHOLD = 80;
    private static final String REPORT = "mutations.xml";

    /**
     * PARTS: how many parts there are. REPORTS: the folder with the folders mutation-part-1, mutation-part-2 and so on.
     * JOINED: the folder for the result; it stays empty when the reports cannot be joined, so one part is never taken for all of them.
     */
    public static void main(String[] args) throws IOException, ParserConfigurationException {
        Path reports = Path.of(System.getenv("REPORTS"));
        Path joined = Path.of(System.getenv("JOINED"));
        try {
            List<String> parts = parts(System.getenv("PARTS"), reports);
            List<Element> mutants = mutants(parts, reports);
            write(mutants, parts, reports, joined);
            long detected = mutants.stream().filter(JoinMutation::detected).count();
            System.out.println("Mutants detected by the tests in the " + parts.size() + " parts together: "
                    + detected + " of " + mutants.size() + ".");
            if (detected * 100 < (long) mutants.size() * THRESHOLD) {
                throw new RefusedException("That is less than " + THRESHOLD + " %.");
            }
        } catch (RefusedException e) {
            System.out.println(e.getMessage());
            System.exit(1);
        }
    }

    /** The folders of the parts: every part has left its report, and there is no other one. */
    private static List<String> parts(String number, Path reports) throws IOException {
        if (number == null || !number.matches("[1-9]\\d?")) {
            throw new RefusedException("The number of the parts of the mutation tests is not given.");
        }
        List<String> expected =
                IntStream.rangeClosed(1, Integer.parseInt(number)).mapToObj(part -> "mutation-part-" + part).toList();
        List<String> found = names(reports);
        for (String part : expected) {
            if (!found.contains(part) || !names(reports.resolve(part)).contains(REPORT)) {
                throw new RefusedException("There is no report of " + part + ", so the classes of this part are not checked.");
            }
        }
        for (String name : found) {
            if (!expected.contains(name)) {
                throw new RefusedException("The report would leave out " + name + ": the parts are " + String.join(", ", expected) + ".");
            }
        }
        return expected;
    }

    private static List<String> names(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    /** The mutants of all the parts. A class may be in one part only: otherwise its mutants would be counted twice. */
    private static List<Element> mutants(List<String> parts, Path reports) throws IOException, ParserConfigurationException {
        List<Element> all = new ArrayList<>();
        Map<String, String> partOf = new HashMap<>();
        for (String part : parts) {
            for (Element mutant : mutants(part, reports.resolve(part).resolve(REPORT))) {
                String mutatedClass = mutatedClass(mutant);
                String first = partOf.putIfAbsent(mutatedClass, part);
                if (first != null && !first.equals(part)) {
                    throw new RefusedException("The mutants of " + mutatedClass + " are in " + first + " and in " + part + " and would be counted twice.");
                }
                all.add(mutant);
            }
        }
        return all;
    }

    /** The mutants of one part. The whole report is read before anything is counted, and it holds nothing but mutants with a result and a class. */
    private static List<Element> mutants(String part, Path report) throws IOException, ParserConfigurationException {
        Element root;
        try {
            root = reader().parse(report.toFile()).getDocumentElement();
        } catch (SAXException e) {
            throw new RefusedException("The report of " + part + " is damaged: " + e.getMessage());
        }
        List<Element> mutants = new ArrayList<>();
        boolean known = root.getTagName().equals("mutations");
        for (Node node = root.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element) {
                known &= element.getTagName().equals("mutation")
                        && element.getAttribute("detected").matches("true|false")
                        && !mutatedClass(element).isBlank();
                mutants.add(element);
            } else {
                known &= node.getTextContent().isBlank();
            }
        }
        if (!known || mutants.isEmpty()) {
            throw new RefusedException("The report of " + part + " has no mutants or something else than mutants with a result and a class.");
        }
        return mutants;
    }

    private static DocumentBuilder reader() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
        // The reports of PIT name no other files, and a report that does is not read.
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        DocumentBuilder reader = factory.newDocumentBuilder();
        // Without it the reader writes about a mistake to the log on its own.
        reader.setErrorHandler(new DefaultHandler());
        return reader;
    }

    private static boolean detected(Element mutant) {
        return mutant.getAttribute("detected").equals("true");
    }

    /** Empty when the mutant names no class or more than one. */
    private static String mutatedClass(Element mutant) {
        NodeList names = mutant.getElementsByTagName("mutatedClass");
        return names.getLength() == 1 ? names.item(0).getTextContent().strip() : "";
    }

    /** One mutations.xml about all the classes, and next to it the pages of each part in a folder of its own. */
    private static void write(List<Element> mutants, List<String> parts, Path reports, Path joined)
            throws IOException, ParserConfigurationException {
        Document document = reader().newDocument();
        Element root = document.createElement("mutations");
        document.appendChild(root);
        for (Element mutant : mutants) {
            root.appendChild(document.createTextNode("\n"));
            root.appendChild(document.importNode(mutant, true));
        }
        root.appendChild(document.createTextNode("\n"));
        for (String part : parts) {
            copyPages(reports.resolve(part), joined.resolve(part));
        }
        DOMImplementationLS writer = (DOMImplementationLS) document.getImplementation();
        writer.createLSSerializer().writeToURI(document, joined.resolve(REPORT).toUri().toString());
    }

    private static void copyPages(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.toList()) {
                Path copy = to.resolve(from.relativize(file));
                if (Files.isDirectory(file)) {
                    Files.createDirectories(copy);
                } else if (!file.equals(from.resolve(REPORT))) {
                    Files.copy(file, copy);
                }
            }
        }
    }

    /** What stops the job; the message goes to the log. */
    private static class RefusedException extends RuntimeException {
        RefusedException(String message) {
            super(message);
        }
    }
}
