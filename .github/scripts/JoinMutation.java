import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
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
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.ls.DOMImplementationLS;
import org.w3c.dom.ls.LSOutput;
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
     * JOINED: the folder for the result; it has no mutations.xml when the reports cannot be joined, so one part is never taken for all of them.
     */
    public static void main(String[] args) throws IOException, ParserConfigurationException {
        Path reports = Path.of(System.getenv("REPORTS"));
        Path joined = Path.of(System.getenv("JOINED"));
        try {
            if (joined.toAbsolutePath().normalize().startsWith(reports.toAbsolutePath().normalize())) {
                throw new RefusedException("JOINED may not lie in REPORTS: the reports would be removed before they are read.");
            }
            removeEarlierResult(joined);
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

    /** The report and the pages of an earlier start are not the result of this one. Nothing else in the folder is touched. */
    private static void removeEarlierResult(Path joined) throws IOException {
        // The report goes first: when a page cannot be removed, no earlier report may stay.
        Files.deleteIfExists(joined.resolve(REPORT));
        for (String name : names(joined)) {
            if (name.matches("mutation-part-\\d+")) {
                try (Stream<Path> files = Files.walk(joined.resolve(name))) {
                    for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                        Files.delete(file);
                    }
                }
            }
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

    /** The mutants of one part. The whole report is read before anything is counted, and it holds nothing but mutants as PIT writes them. */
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
                known &= isMutant(element);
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

    /**
     * As PIT writes it: with a result and a class, without another mutant inside and without a prefix before a name. The summary of the
     * run looks for mutants at any depth and passes over the prefixes, so it would show other numbers than those compared here.
     */
    private static boolean isMutant(Element element) {
        List<Element> inside = elements(element.getElementsByTagName("*"));
        return element.getTagName().equals("mutation")
                && element.getAttribute("detected").matches("true|false")
                && !mutatedClass(element).isBlank()
                && inside.stream().noneMatch(inner -> inner.getTagName().equals("mutation"))
                && Stream.concat(Stream.of(element), inside.stream()).noneMatch(JoinMutation::hasPrefix);
    }

    private static List<Element> elements(NodeList nodes) {
        return IntStream.range(0, nodes.getLength()).mapToObj(number -> (Element) nodes.item(number)).toList();
    }

    private static boolean hasPrefix(Element element) {
        NamedNodeMap values = element.getAttributes();
        return element.getTagName().contains(":")
                || IntStream.range(0, values.getLength()).anyMatch(number -> values.item(number).getNodeName().contains(":"));
    }

    private static boolean detected(Element mutant) {
        return mutant.getAttribute("detected").equals("true");
    }

    /** Empty unless the mutant names one class, right inside it and with a text alone. */
    private static String mutatedClass(Element mutant) {
        List<Element> names = elements(mutant.getElementsByTagName("mutatedClass"));
        boolean one = names.size() == 1
                && names.getFirst().getParentNode() == mutant
                && names.getFirst().getElementsByTagName("*").getLength() == 0;
        return one ? names.getFirst().getTextContent().strip() : "";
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
        // Under its own name only when it is whole: a full disk can break the writing off.
        Path unfinished = joined.resolve(REPORT + ".unfinished");
        DOMImplementationLS writer = (DOMImplementationLS) document.getImplementation();
        LSOutput output = writer.createLSOutput();
        // Closed before the report gets its name: Windows does not rename an open file.
        try (OutputStream file = Files.newOutputStream(unfinished)) {
            output.setByteStream(file);
            writer.createLSSerializer().write(document, output);
        }
        Files.move(unfinished, joined.resolve(REPORT));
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
