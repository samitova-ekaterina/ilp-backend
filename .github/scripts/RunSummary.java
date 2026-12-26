import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Writes the results of one job as a table for the first page of a run.
 * Started by the pipeline without a build: {@code java .github/scripts/RunSummary.java tests}.
 */
public class RunSummary {

    private static final String NO_REPORT = "no report";
    private static final String SUCCESS = "success";
    private static final String NO_RESULT = "the result is missing";
    private static final String DAMAGED = "the report is damaged";
    private static final String NOT_CHECKED = "not checked";
    private static final String GRADLE_REPORT = "TEST-";
    private static final Path COVERAGE_REPORT = Path.of("build/reports/jacoco/test/jacocoTestReport.xml");
    private static final String PROJECT_PAGE =
            "https://sonarcloud.io/project/overview?id=samitova-ekaterina_ilp-backend";

    public static void main(String[] args) {
        List<Row> rows =
                switch (args.length == 1 ? args[0] : "") {
                    case "changes" -> List.of(
                            new Row("Changed files", changes()),
                            new Row("What README says about Docker", outcome("README")));
                    case "style" -> List.of(new Row("Code format: Spotless", outcome("FORMAT")));
                    case "tests" -> List.of(
                            new Row("Fast tests", required("TESTS", gradleTests(Path.of("build/test-results/test")))),
                            new Row(
                                    "Tests with a real PostgreSQL",
                                    required("INTEGRATION_TESTS", gradleTests(Path.of("build/test-results/integrationTest")))),
                            new Row("Coverage of lines", required("COVERAGE", coverage(COVERAGE_REPORT))),
                            new Row("Code analysis: SonarQube Cloud", analysis()),
                            new Row("New issues in the pull request: SonarQube Cloud", newIssues()));
                    case "mutation" -> List.of(new Row(
                            "Mutants detected by the tests",
                            required("MUTATION", mutants(Path.of("build/reports/pitest/mutations.xml")))));
                    case "libraries" -> List.of(
                            new Row("Licences of the libraries", outcome("LICENCES")),
                            new Row("Libraries read by Trivy", required("TRIVY", number("LIBRARIES"))),
                            new Row("Critical vulnerabilities", required("TRIVY", vulnerabilities())));
                    case "image" -> List.of(
                            new Row("Image build", imageBuild()),
                            new Row("Start of the image without settings", outcome("START")));
                    case "local-environment" -> localEnvironment();
                    case "publish" -> List.of(new Row("Image in the registry", publish()));
                    case "deploy" -> deployed("a newer commit of develop");
                    case "return" -> Stream.concat(
                            Stream.of(new Row("Files of the migrations that this version may not know", keptMigrations())),
                            deployed("an earlier commit of develop").stream()).toList();
                    case "pipeline-steps" -> List.of(
                            new Row(
                                    "Tests of the steps with fake docker, git and curl commands",
                                    required("FAKE_COMMANDS", batsTests(Path.of("build/pipeline-tests/fake-commands")))),
                            new Row("Tests with the real docker buildx and a fake registry", required("FAKE_REGISTRY", lookupTests())),
                            new Row(
                                    "Tests of the jobs to run, of All checks, of the vulnerabilities, of the summary, of the parts and of the Compose file",
                                    required("RUN_RULES", batsTests(Path.of("build/pipeline-tests/run-rules")))),
                            new Row("Broken copies of the steps caught by the tests", caught()));
                    default -> throw new IllegalArgumentException(
                            "Unknown part of the summary: changes, style, tests, mutation, libraries, image, "
                                    + "local-environment, publish, deploy, return or pipeline-steps is expected.");
                };
        System.out.println("| Check | Result |");
        System.out.println("| --- | --- |");
        rows.forEach(row -> System.out.println("| " + row.check() + " | " + row.result() + " |"));
        // A result that got lost on its way here must not look like a check that has passed.
        if (rows.stream().anyMatch(row -> row.result().contains(NO_RESULT))) {
            System.exit(1);
        }
    }

    private record Row(String check, String result) {}

    /** The words GitHub uses for the outcome of a step, turned into the words of the summary. */
    private static String outcome(String variable) {
        return switch (String.valueOf(System.getenv(variable))) {
            case SUCCESS -> "passed";
            case "failure" -> "failed";
            case "cancelled" -> "cancelled";
            default -> "not run";
        };
    }

    /** When only .md files changed, the checks of the code are skipped; the reason says what was read. */
    private static String changes() {
        if (!SUCCESS.equals(System.getenv("READ"))) {
            return outcome("READ");
        }
        if (lost("READ", "MARKDOWN_ONLY") || lost("READ", "REASON")) {
            return NO_RESULT;
        }
        String reason = System.getenv("REASON");
        return "true".equals(System.getenv("MARKDOWN_ONLY"))
                ? reason + "; the checks of the code are skipped"
                : "the checks of the code are needed: " + reason;
    }

    /** In a pull request the step waits for the verdict of the service; in develop it only sends the report. */
    private static String analysis() {
        boolean verdict = "pull_request".equals(System.getenv("GITHUB_EVENT_NAME"));
        return switch (String.valueOf(System.getenv("ANALYSIS"))) {
            case SUCCESS ->
                verdict ? "passed" : "sent, the verdict is on [the page of the project](" + PROJECT_PAGE + ")";
            case "failure" -> verdict ? "failed" : "not sent";
            case "cancelled" -> "cancelled";
            default ->
                "true".equals(System.getenv("FROM_FORK"))
                        ? "not run: a pull request from a fork gets no key of the service"
                        : "not run";
        };
    }

    /** Only a pull request has new issues: they are counted after its analysis, also when the verdict is negative. */
    private static String newIssues() {
        if (lost("NEW_ISSUES", "ISSUES")) {
            return NO_RESULT;
        }
        String issues = System.getenv("ISSUES");
        // After a failed analysis the service may still hold the one before it.
        String whose = SUCCESS.equals(System.getenv("ANALYSIS")) ? "" : " in the last analysis that the service has";
        return switch (String.valueOf(System.getenv("NEW_ISSUES"))) {
            case SUCCESS -> "none" + whose;
            case "failure" ->
                issues == null || issues.isBlank() ? "not read: the log says why" : issues + whose + ", see the log";
            case "cancelled" -> "cancelled";
            default -> "not run";
        };
    }

    /** The number alone does not say which library to raise, so the names stand next to it. */
    private static String vulnerabilities() {
        String names = System.getenv("VULNERABILITIES");
        String critical = number("CRITICAL");
        return NO_REPORT.equals(critical) || names == null || names.isBlank() ? critical : critical + ": " + names;
    }

    private static String imageBuild() {
        if (lost("BUILD", "BUILD_SECONDS")) {
            return NO_RESULT;
        }
        String result = outcome("BUILD");
        String seconds = System.getenv("BUILD_SECONDS");
        return SUCCESS.equals(System.getenv("BUILD")) ? result + " in " + seconds + " s" : result;
    }

    /** The script names the reason of a failure. A reason guessed from the missing results became wrong when a check was added between them. */
    private static List<Row> localEnvironment() {
        List<Row> rows = List.of(
                new Row("Image build", outcome("BUILD")),
                new Row(
                        "Start of the database and the server",
                        written("WAITED", waited -> "healthy after " + waited + " s")),
                new Row("Answer of /api/v1/languages", written("LANGUAGES", languages -> languages + " languages")),
                new Row("Removal of the set", written("REMOVED", RunSummary::localRemoval)));
        if (!"failure".equals(System.getenv("CHECK"))) {
            return rows;
        }
        String why = System.getenv("WHY");
        String reason = why == null || why.isBlank() ? "not named: the log says what happened" : why;
        return Stream.concat(rows.stream(), Stream.of(new Row("Why the check failed", reason))).toList();
    }

    /** What the script wrote about one of its actions; without it the row does not guess whether the action failed or was not reached. */
    private static String written(String result, UnaryOperator<String> words) {
        String value = System.getenv(result);
        if (value == null || value.isBlank()) {
            return "failure".equals(System.getenv("CHECK")) ? "no result" : passedOnlyWithResult();
        }
        return words.apply(value);
    }

    private static String localRemoval(String removed) {
        if ("true".equals(removed)) {
            return "removed with its data";
        }
        // The script does not pass without the removal: a check that has passed got this word from another place.
        return SUCCESS.equals(System.getenv("CHECK")) ? NO_RESULT : "not confirmed: the log says why";
    }

    /** A step that has passed writes its results; GitHub gives a result that was not written as an empty value. */
    private static boolean lost(String step, String output) {
        String value = System.getenv(output);
        return SUCCESS.equals(System.getenv(step)) && (value == null || value.isBlank());
    }

    /** A step that has passed leaves its report, and a report without a single result is not one. */
    private static String required(String step, String result) {
        // A step of tests that has passed has no failed test, so a report with one is not the report of that step.
        boolean contradicts = result.contains(" passed, ") && !result.contains(" passed, 0 failed, ");
        boolean whole = !NO_REPORT.equals(result) && !DAMAGED.equals(result) && !contradicts;
        return whole || !SUCCESS.equals(System.getenv(step)) ? result : NO_RESULT;
    }

    /** A check that has passed writes all its results. */
    private static String passedOnlyWithResult() {
        return SUCCESS.equals(System.getenv("CHECK")) ? NO_RESULT : outcome("CHECK");
    }

    /** The address with the checksum names exactly one image; a version is added to the image of its commit. */
    private static String publish() {
        if (!SUCCESS.equals(System.getenv("PUBLISH"))) {
            if (!lost("LOOKUP", "FOUND")) {
                return notPublished();
            }
            // Without the answer of the lookup nothing is published, unless it got lost only on its way to the summary.
            String attempt = System.getenv("ATTEMPT");
            return attempt == null || attempt.isBlank()
                    ? NO_RESULT + ": the lookup did not say whether the image is in the registry"
                    : notPublished() + "; of the lookup " + NO_RESULT;
        }
        // The answer of the lookup says whether the step had to write that the image was there already.
        if (lost("PUBLISH", "ADDRESS")
                || lost("PUBLISH", "FOUND")
                || ("true".equals(System.getenv("FOUND")) && lost("PUBLISH", "AGAIN"))) {
            return NO_RESULT;
        }
        String address = "`" + System.getenv("ADDRESS") + "`";
        if ("tag".equals(System.getenv("GITHUB_REF_TYPE"))) {
            return "the version `" + System.getenv("GITHUB_REF_NAME") + "` is added to " + address;
        }
        return "true".equals(System.getenv("AGAIN"))
                ? "already published, kept: " + address
                : address + ", tagged with the commit `" + System.getenv("GITHUB_SHA") + "`";
    }

    /** The rows of a deployment; another says which commit it is when the image is not of the commit of the run. */
    private static List<Row> deployed(String another) {
        return List.of(
                new Row("Image to deploy", chosenImage(another)),
                new Row("Deployment on Render", deployment()),
                new Row("New version answers", newVersion()),
                new Row("Overall health of the server", health()),
                new Row("Tag develop", developTag()));
    }

    /** The database keeps what newer versions have applied; the owner agrees to it in the form, otherwise nothing is deployed. */
    private static String keptMigrations() {
        boolean chosen = SUCCESS.equals(System.getenv("CHOOSE"));
        String count = String.valueOf(System.getenv("MIGRATIONS"));
        if (!count.matches("\\d+")) {
            return chosen ? NO_RESULT : "not counted";
        }
        if ("0".equals(count)) {
            return "none";
        }
        boolean agreed = "true".equals(System.getenv("KEEP_MIGRATIONS"));
        if (chosen && !agreed) {
            // The script does not pass without the agreement: a choice that has passed got another word from another place.
            return NO_RESULT;
        }
        return count + ", " + (agreed ? "agreed to" : "not agreed to") + " in the form; the log names them";
    }

    /** The image is not always that of the commit of this run: the job Deploy to Render takes the newest one, a return an earlier one. */
    private static String chosenImage(String another) {
        if (!SUCCESS.equals(System.getenv("CHOOSE"))) {
            return "failure".equals(System.getenv("CHOOSE")) ? "not chosen: the log says why" : outcome("CHOOSE");
        }
        if (lost("CHOOSE", "COMMIT") || lost("CHOOSE", "ADDRESS")) {
            return NO_RESULT;
        }
        String commit = System.getenv("COMMIT");
        String address = System.getenv("ADDRESS");
        String which = commit.equals(System.getenv("GITHUB_SHA")) ? "this commit" : another;
        return "`" + address + "`, the image of " + which + " `" + commit + "`";
    }

    /** A service that already runs the chosen commit is not deployed again; a request that Render did not confirm is named. */
    private static String deployment() {
        if (lost("DEPLOY", "REQUEST")) {
            return NO_RESULT;
        }
        String id = System.getenv("DEPLOY_ID");
        return switch (String.valueOf(System.getenv("REQUEST"))) {
            case "already" -> "not asked: the service already runs this commit";
            case "requested" -> "requested" + (id == null || id.isBlank() ? "" : " as `" + id + "`");
            case "unconfirmed" -> "not confirmed: Render did not confirm the request; whether a deployment started is not known";
            default -> "failure".equals(System.getenv("DEPLOY")) ? "not requested: the log says why" : outcome("DEPLOY");
        };
    }

    /** The pipeline waits for the new version for up to 20 minutes: /actuator/info names the commit and readiness is UP. */
    private static String newVersion() {
        if (lost("DEPLOY", "WAITED")) {
            return NO_RESULT;
        }
        // The time is written down as soon as the version has answered, so it is right also when the step failed or was stopped later.
        String waited = System.getenv("WAITED");
        if (waited != null && !waited.isBlank()) {
            return "after " + waited + " s";
        }
        String request = String.valueOf(System.getenv("REQUEST"));
        if (!"requested".equals(request) && !"already".equals(request)) {
            return NOT_CHECKED;
        }
        return switch (String.valueOf(System.getenv("DEPLOY"))) {
            case "failure" ->
                "true".equals(System.getenv("LATE"))
                        ? "not within 20 minutes; when the new version does not start, Render keeps the version before"
                        : "not found out: a command failed while the step waited, the log says which";
            case "cancelled" -> "cancelled: the step was stopped while it waited";
            default -> NOT_CHECKED;
        };
    }

    /** The overall health is reported and not judged: from step 4 on it holds the check of the file storage. */
    private static String health() {
        if (lost("DEPLOY", "HEALTH")) {
            return NO_RESULT;
        }
        String health = System.getenv("HEALTH");
        if (health == null || health.isBlank()) {
            return NOT_CHECKED;
        }
        return "unknown".equals(health) ? "not read" : "`" + health + "`";
    }

    /** The tag develop is set only after the new version answers, so it always names an image that has started on Render. */
    private static String developTag() {
        if (lost("TAG", "DEVELOP")) {
            return NO_RESULT;
        }
        String state = String.valueOf(System.getenv("TAG"));
        if (SUCCESS.equals(state)) {
            return "moved".equals(System.getenv("DEVELOP"))
                    ? "moved to the deployed image"
                    : "already names the deployed image";
        }
        if (!SUCCESS.equals(System.getenv("DEPLOY")) && !"failure".equals(state) && !"cancelled".equals(state)) {
            String waited = System.getenv("WAITED");
            return waited == null || waited.isBlank()
                    ? "not moved: the deployment did not succeed"
                    : "not moved: the step of the deployment ended badly after the new version had answered";
        }
        return stoppedTag(state);
    }

    /** After the write has begun, a stopped step may leave the tag on the image before or on the new one. */
    private static String stoppedTag(String state) {
        if (!"failure".equals(state) && !"cancelled".equals(state)) {
            return "not moved";
        }
        String attempt = System.getenv("ATTEMPT");
        return attempt == null || attempt.isBlank()
                ? "not moved: the step stopped before the write, the log says why"
                : "not confirmed: the step stopped after it began to write the tag to the image of the commit `"
                        + attempt + "`; the log says why";
    }

    /**
     * When a step before the publishing one fails, the publishing step is skipped; the summary names the reason.
     * When the publishing step stops after it began to write to the registry, the write may have passed: it is not confirmed.
     */
    private static String notPublished() {
        if ("failure".equals(System.getenv("VERSION_NAME"))) {
            return "not published: the tag is not a version like v0.1.0";
        }
        if ("failure".equals(System.getenv("LOOKUP"))) {
            return "not published: the registry did not say whether the image of this commit exists";
        }
        if ("failure".equals(System.getenv("TAKE"))) {
            return "not published: the image built by this run was not taken";
        }
        String state = String.valueOf(System.getenv("PUBLISH"));
        String attempt = System.getenv("ATTEMPT");
        if (("failure".equals(state) || "cancelled".equals(state)) && attempt != null && !attempt.isBlank()) {
            return "tag".equals(System.getenv("GITHUB_REF_TYPE"))
                    ? "not confirmed: the step stopped after it began to add the version `" + attempt
                            + "` to the image of this commit; the log says why"
                    : "not confirmed: the step stopped after it began to push the image of the commit `" + attempt
                            + "`; the log says why";
        }
        return outcome("PUBLISH");
    }

    /**
     * Every broken copy of a step must make the tests fail; a copy they miss fails the job. A copy that could not be made,
     * or whose tests did not run to the end, is not checked: it fails the job too, and the row says how many there are.
     */
    private static String caught() {
        if (lost("BROKEN_COPIES", "COPIES")
                || lost("BROKEN_COPIES", "CAUGHT")
                || lost("BROKEN_COPIES", "UNCHECKED")
                || lost("BROKEN_COPIES", "PART")) {
            return NO_RESULT;
        }
        String copies = System.getenv("COPIES");
        String caught = System.getenv("CAUGHT");
        if (copies == null || copies.isBlank() || caught == null || caught.isBlank()) {
            return NO_REPORT;
        }
        String part = System.getenv("PART");
        String result = caught + " of " + copies + (part == null || part.isBlank() ? "" : " in the part " + part);
        String unchecked = System.getenv("UNCHECKED");
        return unchecked == null || unchecked.isBlank() || "0".equals(unchecked)
                ? result
                : result + "; not checked: " + unchecked + ", the log says why";
    }

    /** These tests need WireMock: when it was not downloaded, they do not run, and the row says why. */
    private static String lookupTests() {
        String jar = System.getenv("WIREMOCK_JAR");
        return (jar == null || jar.isBlank()) && !SUCCESS.equals(System.getenv("FAKE_REGISTRY"))
                ? "not run: WireMock was not downloaded"
                : batsTests(Path.of("build/pipeline-tests/fake-registry"));
    }

    private static String number(String variable) {
        String value = System.getenv(variable);
        return value == null || value.isBlank() ? NO_REPORT : value;
    }

    private static String gradleTests(Path folder) {
        try {
            return tests(reports(folder));
        } catch (IOException e) {
            return damaged(folder, e);
        }
    }

    /** One start of bats writes one report. A folder that is there and cannot be opened gives a report that cannot be read. */
    private static String batsTests(Path folder) {
        Path report = folder.resolve("report.xml");
        boolean none = absent(folder) || Files.isDirectory(folder) && absent(report);
        return tests(none ? List.of() : List.of(report));
    }

    /** The numbers stand in each element testsuite: Gradle writes one per test class, bats one per test file. */
    private static String tests(List<Path> reports) {
        if (reports.isEmpty()) {
            return NO_REPORT;
        }
        // The sums are long: numbers that are too large together must not turn into another sum.
        long all = 0;
        long failed = 0;
        long skipped = 0;
        // Each file and each group in it is judged on its own: the numbers of the others must not hide one that is empty or cut.
        for (Path report : reports) {
            String file = report.getFileName().toString();
            long[] numbers = new long[3];
            try {
                read(report, (xml, depth) -> {
                    if (xml.getLocalName().equals("testsuite")) {
                        // A copy under another name would be counted once more; a @DisplayName on a class ends here too.
                        if (file.startsWith(GRADLE_REPORT)
                                && !file.equals(GRADLE_REPORT + xml.getAttributeValue(null, "name") + ".xml")) {
                            throw new XMLStreamException("It is the report of another class.");
                        }
                        long bad = (long) number(xml, "failures") + number(xml, "errors");
                        long left = number(xml, "skipped");
                        if (number(xml, "tests") == 0 || bad + left > number(xml, "tests")) {
                            throw new XMLStreamException("No test, or more failed and skipped tests than tests.");
                        }
                        numbers[0] += number(xml, "tests");
                        numbers[1] += bad;
                        numbers[2] += left;
                    }
                });
            } catch (IOException | XMLStreamException | NumberFormatException e) {
                return damaged(report, e);
            }
            if (numbers[0] == 0) {
                return damaged(report, new XMLStreamException("No test is in it."));
            }
            all += numbers[0];
            failed += numbers[1];
            skipped += numbers[2];
        }
        return (all - failed - skipped) + " passed, " + failed + " failed, " + skipped + " skipped";
    }

    /** The report repeats the counters for every class and package; the totals are the ones directly under the root. */
    private static String coverage(Path report) {
        if (absent(report)) {
            return NO_REPORT;
        }
        // Covered, all, and how many totals the report has.
        long[] lines = new long[3];
        try {
            read(report, (xml, depth) -> {
                if (depth == 2
                        && xml.getLocalName().equals("counter")
                        && "LINE".equals(xml.getAttributeValue(null, "type"))) {
                    lines[0] = number(xml, "covered");
                    lines[1] = lines[0] + number(xml, "missed");
                    if (++lines[2] > 1) {
                        throw new XMLStreamException("Two totals of the lines.");
                    }
                }
            });
        } catch (IOException | XMLStreamException | NumberFormatException e) {
            return damaged(report, e);
        }
        return lines[1] == 0 ? NO_REPORT : String.format(Locale.ROOT, "%.1f %%", 100.0 * lines[0] / lines[1]);
    }

    private static String mutants(Path report) {
        if (absent(report)) {
            return NO_REPORT;
        }
        int[] numbers = new int[2];
        try {
            read(report, (xml, depth) -> {
                if (xml.getLocalName().equals("mutation")) {
                    String detected = String.valueOf(xml.getAttributeValue(null, "detected"));
                    if (!detected.equals("true") && !detected.equals("false")) {
                        throw new XMLStreamException("A mutant without a result.");
                    }
                    numbers[0]++;
                    numbers[1] += detected.equals("true") ? 1 : 0;
                }
            });
        } catch (IOException | XMLStreamException e) {
            return damaged(report, e);
        }
        return numbers[0] == 0 ? NO_REPORT : numbers[1] + " of " + numbers[0];
    }

    /** A link to a file that is gone is there all the same: it is a report that cannot be read, not one that was never written. */
    private static boolean absent(Path path) {
        return Files.notExists(path, LinkOption.NOFOLLOW_LINKS);
    }

    /** Gradle writes TEST-(class).xml into the folder of the run itself; any other file there and any folder inside is not its report. */
    private static List<Path> reports(Path folder) throws IOException {
        if (absent(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().startsWith(GRADLE_REPORT))
                    .filter(file -> file.getFileName().toString().endsWith(".xml"))
                    .sorted()
                    .toList();
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    /** What to do with the start of an element; the root of the report has the depth 1. */
    private interface Element {
        void read(XMLStreamReader xml, int depth) throws XMLStreamException;
    }

    /** Reads the report to its end, so a cut one is noticed also when the numbers stand before the cut. */
    private static void read(Path report, Element element) throws IOException, XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        // The coverage report names a description file that is not saved next to it; it is not needed for reading.
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        try (InputStream input = Files.newInputStream(report)) {
            XMLStreamReader xml = factory.createXMLStreamReader(input);
            int depth = 0;
            while (xml.hasNext()) {
                int event = xml.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    depth++;
                    element.read(xml, depth);
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    depth--;
                }
            }
        }
    }

    /** The error output goes to the log of the job only; the other rows of the table stay. */
    private static String damaged(Path report, Exception reason) {
        System.err.println(report + ": " + reason.getMessage());
        return DAMAGED;
    }

    /** A number that is not there, not whole or below zero makes the report a damaged one. */
    private static int number(XMLStreamReader xml, String name) {
        int value = Integer.parseInt(String.valueOf(xml.getAttributeValue(null, name)));
        if (value < 0) {
            throw new NumberFormatException(name + " is below zero.");
        }
        return value;
    }
}
