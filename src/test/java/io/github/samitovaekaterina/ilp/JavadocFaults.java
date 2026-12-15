package io.github.samitovaekaterina.ilp;

import com.sun.source.doctree.DocCommentTree;
import com.sun.source.doctree.DocTree;
import com.sun.source.doctree.EntityTree;
import com.sun.source.doctree.LiteralTree;
import com.sun.source.doctree.TextTree;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.DocTrees;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePathScanner;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/** Where the descriptions in the code break the rules of docs/code-conventions.md, one list of places per rule. */
final class JavadocFaults {

    // A link or a piece of code stands as this one word, so it counts once and adds no colon or forbidden word.
    private static final String INLINE_TAG = " X ";

    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?])\\s+(?=[A-Z\"(])");

    private static final Pattern LETTER_OR_DIGIT = Pattern.compile("[\\p{L}\\p{N}]");

    // "This method" and the like open a description about itself; "personal" is another word and stays.
    private static final Pattern FORBIDDEN = Pattern.compile(
            "(?i:\\b(person|persons|people)\\b)|\\bThis (method|class|endpoint)\\b|(?i:\\b(e\\.g|i\\.e)\\.)");

    private static final Set<String> MAPPINGS =
            Set.of("GetMapping", "PostMapping", "PutMapping", "PatchMapping", "DeleteMapping", "RequestMapping");

    private static final int EM_DASH = 0x2014;

    private static final int EN_DASH = 0x2013;

    // The same dashes written as HTML, by name or by number.
    private static final Set<String> DASH_ENTITIES = Set.of("mdash", "ndash", "#8212", "#8211", "#x2014", "#x2013");

    private enum Kind {
        TYPE,
        FIELD,
        METHOD
    }

    private record Described(String place, Kind kind, boolean address, DocCommentTree doc) {}

    private final List<Described> described = new ArrayList<>();

    private JavadocFaults(List<JavaFileObject> sources) {
        JavaCompiler compiler = Objects.requireNonNull(
                ToolProvider.getSystemJavaCompiler(), "A JDK is needed: the sources are read by its compiler");
        DiagnosticCollector<JavaFileObject> problems = new DiagnosticCollector<>();
        JavacTask task = (JavacTask) compiler.getTask(null, null, problems, List.of("-proc:none"), null, sources);
        Iterable<? extends CompilationUnitTree> units;
        try {
            units = task.parse();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        List<String> errors = problems.getDiagnostics().stream()
                .filter(problem -> problem.getKind() == Diagnostic.Kind.ERROR)
                .map(Object::toString)
                .toList();
        if (!errors.isEmpty()) {
            throw new IllegalStateException("The sources could not be read: " + errors);
        }
        DocTrees docs = DocTrees.instance(task);
        for (CompilationUnitTree unit : units) {
            new Collector(unit, docs).scan(unit, null);
        }
    }

    static JavadocFaults ofFolder(Path folder) {
        try (Stream<Path> paths = Files.walk(folder)) {
            List<JavaFileObject> sources = paths.filter(path -> path.toString().endsWith(".java"))
                    .sorted()
                    .map(path -> source(folder.relativize(path).toString().replace('\\', '/'), read(path)))
                    .toList();
            if (sources.isEmpty()) {
                throw new IllegalStateException("No source files in " + folder.toAbsolutePath());
            }
            return new JavadocFaults(sources);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static JavadocFaults ofCode(String fileName, String code) {
        return new JavadocFaults(List.of(source(fileName, code)));
    }

    List<String> typesWithoutDescription() {
        return places(d -> d.kind() == Kind.TYPE && d.doc() == null);
    }

    List<String> typesAndFieldsWithMoreThanOneSentence() {
        return places(d ->
                d.kind() != Kind.METHOD && d.doc() != null && sentences(d.doc()).size() != 1);
    }

    List<String> sentencesOver20Words() {
        List<String> faults = new ArrayList<>();
        for (Described d : described) {
            if (d.doc() != null) {
                for (String sentence : sentences(d.doc())) {
                    long count = words(sentence);
                    if (count > 20) {
                        faults.add(d.place() + " (" + count + " words)");
                    }
                }
            }
        }
        return faults;
    }

    List<String> methodsOver80Words() {
        return places(d -> d.kind() == Kind.METHOD && d.doc() != null && words(plain(d.doc())) > 80);
    }

    List<String> blockTags() {
        return places(d -> d.doc() != null && !d.doc().getBlockTags().isEmpty());
    }

    List<String> colonsAndSemicolonsInMethods() {
        return places(d -> d.kind() == Kind.METHOD
                && d.doc() != null
                && (plain(d.doc()).contains(":") || plain(d.doc()).contains(";")));
    }

    List<String> methodsNotOpeningWithAVerb() {
        return places(d -> d.kind() == Kind.METHOD && d.doc() != null && !opensWithAVerb(plain(d.doc())));
    }

    List<String> forbiddenWords() {
        return places(d -> d.doc() != null && FORBIDDEN.matcher(plain(d.doc())).find());
    }

    List<String> dashes() {
        return places(d -> d.doc() != null && hasDash(d.doc()));
    }

    List<String> addressMethodsWithDescriptions() {
        return places(d -> d.address() && d.doc() != null);
    }

    List<String> all() {
        return Stream.of(
                        typesWithoutDescription(),
                        typesAndFieldsWithMoreThanOneSentence(),
                        sentencesOver20Words(),
                        methodsOver80Words(),
                        blockTags(),
                        colonsAndSemicolonsInMethods(),
                        methodsNotOpeningWithAVerb(),
                        forbiddenWords(),
                        dashes(),
                        addressMethodsWithDescriptions())
                .flatMap(List::stream)
                .toList();
    }

    private List<String> places(Predicate<Described> broken) {
        return described.stream().filter(broken).map(Described::place).toList();
    }

    private static List<String> sentences(DocCommentTree doc) {
        return Arrays.stream(SENTENCE_END.split(plain(doc)))
                .filter(sentence -> !sentence.isBlank())
                .toList();
    }

    private static long words(String text) {
        return Arrays.stream(text.split("\\s+"))
                .filter(word -> LETTER_OR_DIGIT.matcher(word).find())
                .count();
    }

    // The summary says what the method does: "Saves" or "Is" fits, "Return" and "Refuses" do not.
    private static boolean opensWithAVerb(String text) {
        String first = text.split("\\s+")[0].replaceAll("[^\\p{L}]+$", "");
        return first.endsWith("s") && !first.equals("Refuses");
    }

    private static String plain(DocCommentTree doc) {
        StringBuilder text = new StringBuilder();
        for (DocTree part : doc.getFullBody()) {
            switch (part.getKind()) {
                case TEXT -> text.append(((TextTree) part).getBody());
                case ENTITY -> text.append(part);
                case START_ELEMENT, END_ELEMENT -> text.append(' ');
                default -> text.append(INLINE_TAG);
            }
        }
        return text.toString().replaceAll("\\s+", " ").strip();
    }

    // The printed form of a description spells other letters as codes, so the text is taken from each part.
    private static boolean hasDash(DocCommentTree doc) {
        for (DocTree part : doc.getFullBody()) {
            String text = switch (part.getKind()) {
                case TEXT -> ((TextTree) part).getBody();
                case CODE, LITERAL -> ((LiteralTree) part).getBody().getBody();
                case ENTITY ->
                    DASH_ENTITIES.contains(((EntityTree) part).getName().toString()) ? Character.toString(EM_DASH) : "";
                default -> "";
            };
            if (text.indexOf(EM_DASH) >= 0 || text.indexOf(EN_DASH) >= 0) {
                return true;
            }
        }
        return false;
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static JavaFileObject source(String name, String code) {
        return new SimpleJavaFileObject(URI.create("string:///" + name), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return code;
            }
        };
    }

    // Visits the types and their members; the bodies of methods and the values of fields are not entered.
    private final class Collector extends TreePathScanner<Void, Void> {

        private final CompilationUnitTree unit;
        private final DocTrees docs;
        private final String file;

        Collector(CompilationUnitTree unit, DocTrees docs) {
            this.unit = unit;
            this.docs = docs;
            this.file = unit.getSourceFile().toUri().getPath().substring(1);
        }

        @Override
        public Void visitClass(ClassTree type, Void unused) {
            if (!type.getSimpleName().isEmpty()) {
                add(Kind.TYPE, type.getSimpleName().toString(), type, false);
                return super.visitClass(type, unused);
            }
            return null;
        }

        @Override
        public Void visitMethod(MethodTree method, Void unused) {
            boolean constructor = method.getName().contentEquals("<init>");
            String name = constructor ? "constructor" : method.getName().toString();
            add(Kind.METHOD, name, method, isAddress(method));
            return null;
        }

        @Override
        public Void visitVariable(VariableTree field, Void unused) {
            add(Kind.FIELD, field.getName().toString(), field, false);
            return null;
        }

        private void add(Kind kind, String name, Tree tree, boolean address) {
            long line =
                    unit.getLineMap().getLineNumber(docs.getSourcePositions().getStartPosition(unit, tree));
            String place = file + ":" + line + " " + name;
            described.add(new Described(place, kind, address, docs.getDocCommentTree(getCurrentPath())));
        }

        private static boolean isAddress(MethodTree method) {
            for (AnnotationTree annotation : method.getModifiers().getAnnotations()) {
                String type = annotation.getAnnotationType().toString();
                if (MAPPINGS.contains(type.substring(type.lastIndexOf('.') + 1))) {
                    return true;
                }
            }
            return false;
        }
    }
}
