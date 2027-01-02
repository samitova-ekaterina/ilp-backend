package io.github.samitovaekaterina.ilp;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.annotatedWith;
import static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.metaAnnotatedWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.AccessTarget.CodeUnitAccessTarget;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnitAccess;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMember;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.time.ClockConfig;
import io.github.samitovaekaterina.ilp.common.web.ApiDescriptionCustomizer;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.coreexample.KeepsTheBorder;
import io.github.samitovaekaterina.ilp.coreexample.ReachesOutOfTheCore;
import io.github.samitovaekaterina.ilp.groups.model.GroupMembership;
import io.github.samitovaekaterina.ilp.groups.model.LearningLink;
import io.github.samitovaekaterina.ilp.groups.repository.LearningLinkRepository;
import io.github.samitovaekaterina.ilp.groups.repository.StudyGroupRepository;
import io.github.samitovaekaterina.ilp.groups.service.LearningLinks;
import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.model.Flag;
import io.github.samitovaekaterina.ilp.materials.model.Task;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfBoxReader;
import io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.materials.service.AnswerCorrection;
import io.github.samitovaekaterina.ilp.materials.service.ExerciseExclusion;
import io.github.samitovaekaterina.ilp.materials.service.MaterialApproval;
import io.github.samitovaekaterina.ilp.materials.service.PlaceConfirmation;
import io.github.samitovaekaterina.ilp.moduleexample.WideRepository;
import io.github.samitovaekaterina.ilp.moduleexample.model.ExampleMaterial;
import io.github.samitovaekaterina.ilp.moduleexample.persistence.MarkedRepository;
import io.github.samitovaekaterina.ilp.moduleexample.repository.ErasingRepository;
import io.github.samitovaekaterina.ilp.moduleexample.repository.UpwardRepository;
import io.github.samitovaekaterina.ilp.moduleexample.service.ReachesPastAService;
import io.github.samitovaekaterina.ilp.oneplaceexample.ChangePastTheOnePlace;
import io.github.samitovaekaterina.ilp.oneplaceexample.ExampleGroups;
import io.github.samitovaekaterina.ilp.oneplaceexample.ExampleMembership;
import io.github.samitovaekaterina.ilp.oneplaceexample.ExampleOnePlace;
import io.github.samitovaekaterina.ilp.oneplaceexample.ExampleRow;
import io.github.samitovaekaterina.ilp.oneplaceexample.ExampleRows;
import io.github.samitovaekaterina.ilp.oneplaceexample.ExampleTwoLocks;
import io.github.samitovaekaterina.ilp.practice.model.TaskIssue;
import io.github.samitovaekaterina.ilp.practice.repository.TaskIssueRepository;
import io.github.samitovaekaterina.ilp.practice.service.Attempts;
import io.github.samitovaekaterina.ilp.reference.service.BodyValidator;
import io.github.samitovaekaterina.ilp.refusalsexample.AddressesWithACommonRefusal;
import io.github.samitovaekaterina.ilp.refusalsexample.AddressesWithoutAList;
import io.github.samitovaekaterina.ilp.timeexample.TimePastTheClock;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.repository.AppUserRepository;
import io.github.samitovaekaterina.ilp.users.service.Accounts;
import io.github.samitovaekaterina.tableexample.module.model.HeirTable;
import io.github.samitovaekaterina.tableexample.module.persistence.StrayKey;
import io.github.samitovaekaterina.tableexample.module.persistence.StrayParent;
import io.github.samitovaekaterina.tableexample.module.persistence.StrayTable;
import io.github.samitovaekaterina.tableexample.shared.OpenBase;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.MappedSuperclass;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.CurrentTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.RepositoryDefinition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

class ArchitectureTest {

    private static final String ROOT = "io.github.samitovaekaterina.ilp";

    private static final JavaClasses CODE = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    // The names of the methods that only read a row: the other public methods of its class change it.
    private static final String READING = "(get|is)[A-Z].*";

    private static final String LOCK = "lockById";

    private static final Set<List<String>> NUMBER_OF_A_ROW = Set.of(List.of("long"), List.of("java.lang.Long"));

    // A row class, its one place and a class that breaks the rule on purpose; they lie with the tests.
    private static final JavaClasses EXAMPLE =
            new ClassFileImporter().importPackages(ExampleRow.class.getPackageName());

    // Example addresses that break the rules of refusals on purpose; they lie with the tests too.
    private static final JavaClasses ADDRESSES_EXAMPLE =
            new ClassFileImporter().importPackages(AddressesWithoutAList.class.getPackageName());

    // An example that learns the present moment past the common clock; it lies with the tests too.
    private static final JavaClasses TIME_EXAMPLE =
            new ClassFileImporter().importPackages(TimePastTheClock.class.getPackageName());

    private static final String MATERIALS = ROOT + ".materials";

    private static final String PRACTICE = ROOT + ".practice";

    private static final String CORE_OF_THE_PARSING = MATERIALS + ".parsing.core";

    // A core that keeps its border and one that leaves it in every forbidden way; they lie with the tests too.
    private static final String CORE_EXAMPLE_PACKAGE = ReachesOutOfTheCore.class.getPackageName();

    private static final JavaClasses CORE_EXAMPLE = new ClassFileImporter().importPackages(CORE_EXAMPLE_PACKAGE);

    // What a core may use of java.lang and java.util: a class that only holds or computes values, and never its heirs.
    private static final Set<Class<?>> FOR_A_CORE = Set.of(
            Object.class,
            Record.class,
            Enum.class,
            String.class,
            StringBuilder.class,
            CharSequence.class,
            Character.class,
            Boolean.class,
            Integer.class,
            Long.class,
            Float.class,
            Double.class,
            Math.class,
            Comparable.class,
            Iterable.class,
            Collection.class,
            Collections.class,
            Comparator.class,
            Iterator.class,
            List.class,
            ArrayList.class,
            Arrays.class,
            Set.class,
            HashSet.class,
            EnumSet.class,
            BitSet.class,
            Map.class,
            Map.Entry.class,
            SortedMap.class,
            HashMap.class,
            TreeMap.class,
            EnumMap.class,
            Locale.class,
            Objects.class,
            Optional.class,
            OptionalInt.class,
            OptionalDouble.class);

    private static final Set<String> WITHOUT_A_BODY =
            Set.of("void", ResponseEntity.class.getName() + "<" + Void.class.getName() + ">");

    private static final String MODULE_EXAMPLE_PACKAGE = ROOT + ".moduleexample";

    // The code of the application with a module that breaks the rules on purpose; the module lies with the tests.
    private static final JavaClasses MODULE_EXAMPLE = new ClassFileImporter()
            .withImportOption(location -> ImportOption.Predefined.DO_NOT_INCLUDE_TESTS.includes(location)
                    || location.contains("/moduleexample/"))
            .importPackages(ROOT);

    // Table classes that break the rule and lie where a check of one package would not look.
    private static final String TABLE_EXAMPLE_PACKAGE = "io.github.samitovaekaterina.tableexample.module";

    private static final JavaClasses TABLE_EXAMPLE =
            new ClassFileImporter().importPackages(TABLE_EXAMPLE_PACKAGE, OpenBase.class.getPackageName());

    private static final Pattern DELETING_NAME = Pattern.compile("^(delete|remove)");

    private static final Pattern DELETING_QUERY = Pattern.compile("\\b(delete|truncate)\\b", Pattern.CASE_INSENSITIVE);

    // A query without a text is made by the library from such a name, and only these names are used here.
    private static final Pattern READING_OR_SAVING_NAME = Pattern.compile("^(find|count|exists|save)");

    // With one of these, also inside another mark, the library does not make the query from the name.
    private static final List<Class<? extends Annotation>> NOT_MADE_OF_A_NAME =
            List.of(Query.class, Modifying.class, Procedure.class);

    // The calls that answer with the present moment of the system though their name is not "now".
    // They are looked for with the heirs of the class: GregorianCalendar.getInstance() is the method of Calendar,
    // and Clock.system() is caught as one of InstantSource.
    private static final Map<Class<?>, Set<String>> CLOCKS_OF_THE_SYSTEM = Map.of(
            Clock.class,
            Set.of("systemUTC", "systemDefaultZone", "tickMillis", "tickSeconds", "tickMinutes"),
            InstantSource.class,
            Set.of("system"),
            System.class,
            Set.of("currentTimeMillis"),
            Calendar.class,
            Set.of("getInstance"));

    // With these on a field or on its getter, also inside another mark, a library or the database sets the moment, and
    // a
    // test cannot move it.
    private static final List<Class<? extends Annotation>> TIME_SET_BY_A_LIBRARY = List.of(
            CreationTimestamp.class,
            UpdateTimestamp.class,
            CurrentTimestamp.class,
            CreatedDate.class,
            LastModifiedDate.class);

    // The parser is seen only in its package, and the classes inside it belong to it.
    private static final String NAME_OF_THE_PARSER_OF_PDF =
            PdfBoxReader.class.getPackageName().replace(".", "\\.") + "\\.MeasuringParser(\\$.*)?";

    private static final Set<String> NAMES_OF_THE_PRESENT = Set.of("now", "dateNow");

    @Test
    void layersDependOnlyDownwards() {
        layersGoDownwards().check(CODE);
    }

    @Test
    void moduleUsesAnotherModuleOnlyThroughItsService() {
        modulesMeetOnlyInTheServices().check(CODE);
    }

    @Test
    void theRuleOfTheLayersNamesARepositoryThatCallsAService() {
        ArchRule rule = layersGoDownwards();

        assertThatThrownBy(() -> rule.check(MODULE_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(UpwardRepository.class.getSimpleName())
                .hasMessageContaining("callsTheServiceAboveIt")
                .hasMessageNotContaining(MATERIALS);
    }

    @Test
    void theRuleOfTheModulesNamesATableClassTakenFromAnotherModule() {
        ArchRule rule = modulesMeetOnlyInTheServices();

        assertThatThrownBy(() -> rule.check(MODULE_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(ReachesPastAService.class.getSimpleName())
                .hasMessageContaining("takesATableClassOfAnotherModule")
                .hasMessageNotContaining("describe");
    }

    @Test
    void theTableClassesOfTheMaterialsAndOfThePracticeAreChangedOnlyByNamedActions() {
        tableClassesChangeOnlyByNamedActions(MATERIALS).check(CODE);
        tableClassesChangeOnlyByNamedActions(PRACTICE).check(CODE);
    }

    @Test
    void theRuleOfNamedActionsNamesASetterAndAnOpenFieldAndNotAnAction() {
        ArchRule rule = tableClassesChangeOnlyByNamedActions(MODULE_EXAMPLE_PACKAGE);

        assertThatThrownBy(() -> rule.check(MODULE_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(ExampleMaterial.class.getSimpleName() + ".setName(")
                .hasMessageContaining(ExampleMaterial.class.getSimpleName() + ".openNote")
                .hasMessageNotContaining(".rename(")
                .hasMessageNotContaining(".settle(")
                .hasMessageNotContaining(".getName(");
    }

    @Test
    void theRuleOfNamedActionsNamesAnInheritedSetterAndATableClassInAnotherPackage() {
        ArchRule rule = tableClassesChangeOnlyByNamedActions(TABLE_EXAMPLE_PACKAGE);

        assertThatThrownBy(() -> rule.check(TABLE_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(HeirTable.class.getSimpleName() + " has the public setter")
                .hasMessageContaining(OpenBase.class.getSimpleName() + ".setOwner(")
                .hasMessageContaining(StrayTable.class.getSimpleName() + " has the public setter")
                .hasMessageContaining(StrayTable.class.getSimpleName() + ".setNote(")
                .hasMessageContaining(StrayKey.class.getSimpleName() + " has the public setter")
                .hasMessageContaining(StrayParent.class.getSimpleName() + " has the public setter");
    }

    @Test
    void theRepositoriesOfTheMaterialsAndOfThePracticeDeleteNothing() {
        repositoriesDeleteNothing(MATERIALS).check(CODE);
        namedQueriesAreNotDeclared(MATERIALS).check(CODE);
        repositoriesDeleteNothing(PRACTICE).check(CODE);
        namedQueriesAreNotDeclared(PRACTICE).check(CODE);
    }

    @Test
    void theRuleOfNamedQueriesNamesBothKindsOfThem() {
        ArchRule rule = namedQueriesAreNotDeclared(MODULE_EXAMPLE_PACKAGE);

        assertThatThrownBy(() -> rule.check(MODULE_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(ExampleMaterial.class.getSimpleName() + " declares @NamedQuery")
                .hasMessageContaining(ExampleMaterial.class.getSimpleName() + " declares @NamedNativeQuery");
    }

    @Test
    void theRuleOfTheRepositoriesNamesAWideParentAndEveryWayToDelete() {
        ArchRule rule = repositoriesDeleteNothing(MODULE_EXAMPLE_PACKAGE);

        assertThatThrownBy(() -> rule.check(MODULE_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(WideRepository.class.getSimpleName() + " is not an interface with the one parent")
                .hasMessageContaining(
                        UpwardRepository.class.getSimpleName() + " is not an interface with the one parent")
                .hasMessageContaining(ErasingRepository.class.getSimpleName() + ".deleteById(")
                .hasMessageContaining(".removeByName(java.lang.String) deletes rows")
                .hasMessageContaining(".clean(java.lang.String) deletes rows")
                .hasMessageContaining(".empty() deletes rows")
                .hasMessageContaining(".findAndSweep(java.lang.String) does not show what its query does")
                .hasMessageContaining(".findAndErase(java.lang.String) does not show what its query does")
                .hasMessageContaining(".findByAMark(java.lang.String) does not show what its query does")
                .hasMessageContaining(".findAndChange(java.lang.String) does not show what its query does")
                .hasMessageContaining(".findAndCall(java.lang.String) does not show what its query does")
                .hasMessageContaining(".wipe(java.lang.String) does not show what its query does")
                .hasMessageContaining(
                        MarkedRepository.class.getSimpleName() + " is not an interface with the one parent")
                .hasMessageContaining(MarkedRepository.class.getSimpleName() + ".deleteById(")
                .hasMessageNotContaining(ErasingRepository.class.getSimpleName() + " is not")
                .hasMessageNotContaining(".save(")
                .hasMessageNotContaining(".findById(")
                .hasMessageNotContaining(".newest(")
                .hasMessageNotContaining(".countByName(");
    }

    @Test
    void onlyTheBodyValidatorKnowsTheLibraryOfSchemas() {
        onlyTheBodyValidatorCallsTheLibraryOfSchemas().check(CODE);
    }

    @Test
    void theRuleOfTheLibraryNamesAnotherClassThatCallsIt() {
        ArchRule rule = onlyTheBodyValidatorCallsTheLibraryOfSchemas();

        assertThatThrownBy(() -> rule.check(MODULE_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("callsTheLibraryItself")
                .hasMessageNotContaining(BodyValidator.class.getSimpleName() + ".");
    }

    @Test
    void onlyTheReaderOfPdfKnowsItsLibrary() {
        onlyTheReaderOfPdfCallsItsLibrary().check(CODE);
    }

    @Test
    void theRuleOfTheLibraryOfPdfNamesAnotherClassThatCallsEitherPartOfIt() {
        ArchRule rule = onlyTheReaderOfPdfCallsItsLibrary();

        assertThatThrownBy(() -> rule.check(MODULE_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("countsThePagesByTheLibraryItself")
                .hasMessageContaining("asksAFontOfTheLibrary")
                .hasMessageNotContaining("<" + PdfBoxReader.class.getName());
        // A neighbour of the reader in the same package gets no leave either.
        JavaClasses neighbour = new ClassFileImporter().importClasses(TestPdfs.class);
        assertThatThrownBy(() -> rule.check(neighbour))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(TestPdfs.class.getSimpleName());
    }

    @Test
    void theCoreOfTheParsingOnlyComputes() {
        aCoreOnlyComputes(CORE_OF_THE_PARSING).check(CODE);
    }

    @Test
    void theRuleOfTheCoreNamesEveryWayOutOfACoreAndNothingThatACoreMayUse() {
        ArchRule rule = aCoreOnlyComputes(CORE_EXAMPLE_PACKAGE);
        // Every method of the example is one way out, so a way that the rule stops naming is noticed.
        List<String> waysOut = Arrays.stream(ReachesOutOfTheCore.class.getDeclaredMethods())
                .filter(method -> !method.isSynthetic())
                .map(method -> "." + method.getName() + "(")
                .toList();

        assertThat(waysOut).isNotEmpty();
        assertThatThrownBy(() -> rule.check(CORE_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .message()
                .contains(waysOut)
                .doesNotContain(KeepsTheBorder.class.getSimpleName());
    }

    @Test
    void controllersDoNotReturnTableClasses() {
        methods()
                .that()
                .areDeclaredInClassesThat()
                .areAnnotatedWith(RestController.class)
                .should(notReturnTableClasses())
                .check(CODE);
    }

    @Test
    void anAccountIsChangedOnlyByAccountsAndUnderTheLockOfItsRow() {
        changedOnlyBy(Accounts.class, AppUser.class).check(CODE);
        changesOnlyUnderTheLock(Accounts.class, AppUser.class, AppUserRepository.class)
                .check(CODE);
    }

    @Test
    void aLearningLinkIsChangedOnlyByLearningLinksAndUnderTheLockOfItsRow() {
        changedOnlyBy(LearningLinks.class, LearningLink.class).check(CODE);
        changesOnlyUnderTheLock(LearningLinks.class, LearningLink.class, LearningLinkRepository.class)
                .check(CODE);
    }

    @Test
    void aMembershipIsChangedOnlyByLearningLinksAndUnderTheLocksOfItsGroupAndItsLink() {
        changedOnlyBy(LearningLinks.class, GroupMembership.class).check(CODE);
        changesOnlyUnderTheLock(
                        LearningLinks.class,
                        GroupMembership.class,
                        StudyGroupRepository.class,
                        LearningLinkRepository.class)
                .check(CODE);
    }

    @Test
    void aFlagIsChangedOnlyByTheChecksOfTheAuthorAndUnderTheLockOfItsMaterial() {
        existingRowsChangedOnlyBy(List.of(PlaceConfirmation.class, AnswerCorrection.class), Flag.class)
                .check(CODE);
        changesOnlyUnderTheLock(PlaceConfirmation.class, Flag.class, MaterialRepository.class)
                .check(CODE);
        changesOnlyUnderTheLock(AnswerCorrection.class, Flag.class, MaterialRepository.class)
                .check(CODE);
    }

    @Test
    void aTaskIsChangedOnlyByTheCorrectionOfAnswersAndUnderTheLockOfItsMaterial() {
        existingRowsChangedOnlyBy(List.of(AnswerCorrection.class), Task.class).check(CODE);
        changesOnlyUnderTheLock(AnswerCorrection.class, Task.class, MaterialRepository.class)
                .check(CODE);
    }

    @Test
    void anExerciseIsChangedOnlyByItsExclusionAndItsApprovalAndUnderTheLockOfItsMaterial() {
        existingRowsChangedOnlyBy(List.of(ExerciseExclusion.class, MaterialApproval.class), Exercise.class)
                .check(CODE);
        changesOnlyUnderTheLock(ExerciseExclusion.class, Exercise.class, MaterialRepository.class)
                .check(CODE);
        changesOnlyUnderTheLock(MaterialApproval.class, Exercise.class, MaterialRepository.class)
                .check(CODE);
    }

    @Test
    void anIssuedTaskIsChangedOnlyByTheAttemptsAndUnderTheLockOfItsRow() {
        existingRowsChangedOnlyBy(List.of(Attempts.class), TaskIssue.class).check(CODE);
        changesOnlyUnderTheLock(Attempts.class, TaskIssue.class, TaskIssueRepository.class)
                .check(CODE);
    }

    // Any class may create a row; a static method that is given a row, or what may hide one, can change it.
    @Test
    void theRuleOfSeveralPlacesLetsAnyClassCreateARowAndNamesOneThatChangesIt() {
        ArchRule rule =
                existingRowsChangedOnlyBy(List.of(ExampleOnePlace.class, ExampleTwoLocks.class), ExampleRow.class);

        assertThatThrownBy(() -> rule.check(EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(ChangePastTheOnePlace.class.getSimpleName() + ".rename(")
                .hasMessageContaining(ChangePastTheOnePlace.class.getSimpleName() + ".renameByAReference(")
                .hasMessageContaining(ChangePastTheOnePlace.class.getSimpleName() + ".clear(")
                .hasMessageNotContaining(ChangePastTheOnePlace.class.getSimpleName() + ".create(")
                .hasMessageNotContaining(ChangePastTheOnePlace.class.getSimpleName() + ".createFor(")
                .hasMessageNotContaining("<" + ExampleOnePlace.class.getName());
    }

    @Test
    void theRuleOfOnePlaceNamesAClassThatChangesARowPastThatPlaceByACallOrByAReference() {
        ArchRule rule = changedOnlyBy(ExampleOnePlace.class, ExampleRow.class);

        // Only the change is named: the same class reads the row too, and reading is free.
        assertThatThrownBy(() -> rule.check(EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(ChangePastTheOnePlace.class.getSimpleName() + ".rename(")
                .hasMessageContaining(ChangePastTheOnePlace.class.getSimpleName() + ".renameByAReference(")
                .hasMessageContaining(".changeName(")
                .hasMessageNotContaining(".getName(")
                .hasMessageNotContaining(".isNamed(");
    }

    @Test
    void theRuleOfOnePlaceNamesAChangeMadeWithoutTheLockAndNotTheOneMadeUnderIt() {
        ArchRule rule = changesOnlyUnderTheLock(ExampleOnePlace.class, ExampleRow.class, ExampleRows.class);

        assertThatThrownBy(() -> rule.check(EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("changeWithoutTheLock")
                .hasMessageContaining("changeByItsOwnAnswerWithoutTheLock")
                .hasMessageContaining("changeByAStaticMethodWithoutTheLock")
                .hasMessageContaining("changeSeveralByAStaticMethodWithoutTheLock")
                .hasMessageContaining("changeByAMethodOfTheParentWithoutTheLock")
                .hasMessageContaining("changeAnythingByAStaticMethodWithoutTheLock")
                .hasMessageContaining("changeAfterTheSearchOfTheSameNameAsTheLocking")
                .hasMessageContaining("changeAfterASearchOfTheStoreByTheNameOfTheLock")
                .hasMessageContaining("changeAfterAReferenceToThatSearch")
                .hasMessageNotContaining("createByTheNameOfAChangeWithoutALock")
                .hasMessageNotContaining("createWithEveryPlainValueWithoutALock")
                .hasMessageNotContaining("createWithoutALock")
                .hasMessageNotContaining("changeUnderTheLock");
    }

    @Test
    void theRuleOfTwoLocksNamesEachChangeThatForgetsOneOfThemAndSeesALockTakenByAReference() {
        ArchRule rule = changesOnlyUnderTheLock(
                ExampleTwoLocks.class, ExampleMembership.class, ExampleGroups.class, ExampleRows.class);

        assertThatThrownBy(() -> rule.check(EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("leaveUnderTheGroupLockOnly")
                .hasMessageContaining("without the lock of " + ExampleRows.class.getSimpleName())
                .hasMessageContaining("leaveUnderTheRowLockOnly")
                .hasMessageContaining("without the lock of " + ExampleGroups.class.getSimpleName())
                .hasMessageNotContaining("leaveUnderBothLocks");
    }

    @Test
    void everyAddressNamesItsOwnRefusals() {
        addressesNameTheirRefusals().check(CODE);
    }

    @Test
    void noAddressNamesARefusalThatEveryAddressGetsAnyway() {
        addressesNameNoCommonRefusal().check(CODE);
    }

    @Test
    void anAddressThatChangesSomethingNamesTheTypeOfItsAnswer() {
        changesNameTheTypeOfTheirAnswer().check(CODE);
    }

    @Test
    void theRuleOfTheTypeNamesEveryAddressThatHidesIt() {
        assertThatThrownBy(() -> changesNameTheTypeOfTheirAnswer().check(ADDRESSES_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("hidesTheTypeOfAPost")
                .hasMessageContaining("hidesTheTypeOfAPut")
                .hasMessageContaining("hidesTheTypeOfAPatch")
                .hasMessageContaining("hidesTheTypeOfADelete")
                .hasMessageContaining("hidesTheTypeOfAnyRequest")
                .hasMessageContaining("namesAnyType")
                .hasMessageContaining("namesATextToo")
                .hasMessageNotContaining("namesItsType")
                .hasMessageNotContaining("answersWithoutABody")
                .hasMessageNotContaining("answersNothing")
                .hasMessageNotContaining("onlyReads");
    }

    @Test
    void noAddressTakesAPageOrAnOrderOfSpring() {
        addressesTakeNoPageOrOrderOfSpring().check(CODE);
    }

    @Test
    void theRuleOfThePageNamesEveryAddressThatLetsSpringReadIt() {
        assertThatThrownBy(() -> addressesTakeNoPageOrOrderOfSpring().check(ADDRESSES_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("takesAPageable")
                .hasMessageContaining("takesARequestOfAPage")
                .hasMessageContaining("takesASort")
                .hasMessageContaining("takesItAfterAName")
                .hasMessageContaining("fillsTheModelFromAPage")
                .hasMessageContaining("preparesTheBindingWithAPage")
                .hasMessageContaining("answersAFaultWithAPage")
                .hasMessageNotContaining("takesTheParameters")
                .hasMessageNotContaining("isNoAddress");
    }

    @Test
    void theRuleOfTheListNamesAnAddressWithoutIt() {
        assertThatThrownBy(() -> addressesNameTheirRefusals().check(ADDRESSES_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(AddressesWithoutAList.class.getSimpleName())
                .hasMessageContaining("withoutAnyList")
                .hasMessageNotContaining("withTheList")
                .hasMessageNotContaining(AddressesWithACommonRefusal.class.getSimpleName());
    }

    @Test
    void theRuleOfTheCommonRefusalsNamesAnAddressThatListsOne() {
        assertThatThrownBy(() -> addressesNameNoCommonRefusal().check(ADDRESSES_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("namesTheTokenRefusal")
                .hasMessageContaining(ErrorCode.CSRF.getCode())
                .hasMessageNotContaining("namesOnlyItsOwnRefusals")
                .hasMessageNotContaining("withTheList");
    }

    @Test
    void theTimeIsTakenOnlyFromTheCommonClock() {
        timeComesFromTheCommonClock().check(CODE);
    }

    @Test
    void theRuleOfTheClockNamesTheFieldsAndTheGetterThatALibraryFillsWithTheTime() {
        ArchRule rule = timeComesFromTheCommonClock();

        assertThatThrownBy(() -> rule.check(TIME_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(".setAtTheCreation gets")
                .hasMessageContaining(".setAtEveryChange gets")
                .hasMessageContaining(".setByTheDatabase gets")
                .hasMessageContaining(".setBySpringAtTheCreation gets")
                .hasMessageContaining(".setBySpringAtEveryChange gets")
                .hasMessageContaining(".setByAMarkAtTheCreation gets")
                .hasMessageContaining(".setByAMarkAtEveryChange gets")
                .hasMessageContaining(".getSetThroughAMethod() gets");
    }

    @Test
    void theRuleOfTheClockNamesTheWaysPastItAndNotTheTimeOfAGivenClock() {
        ArchRule rule = timeComesFromTheCommonClock();

        assertThatThrownBy(() -> rule.check(TIME_EXAMPLE))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(".byItself()")
                .hasMessageContaining(".inAZone()")
                .hasMessageContaining(".byAReference()")
                .hasMessageContaining(".insideALambda()")
                .hasMessageContaining(".inMilliseconds()")
                .hasMessageContaining(".asADate()")
                .hasMessageContaining(".byACalendar()")
                .hasMessageContaining(".byACalendarThroughItsHeir()")
                .hasMessageContaining(".byACalendarOfACountryThroughItsHeir()")
                .hasMessageContaining(".byANewCalendar()")
                .hasMessageContaining(".byACalendarOfAZone()")
                .hasMessageContaining(".byACalendarOfACountry()")
                .hasMessageContaining(".byACalendarOfAZoneAndACountry()")
                .hasMessageContaining(".byAnotherChronology()")
                .hasMessageContaining(".byAClockOfItsOwn()")
                .hasMessageContaining(".byAClockOfTheWorld()")
                .hasMessageContaining(".byAClockOfTheComputer()")
                .hasMessageContaining(".byATickingClock()")
                .hasMessageContaining(".byAClockThatTicksInMilliseconds()")
                .hasMessageContaining(".byAClockThatTicksInMinutes()")
                .hasMessageContaining(".byASource()")
                .hasMessageNotContaining(".byAGivenDate(")
                .hasMessageNotContaining(".byTheGivenClock(");
    }

    private static ArchRule layersGoDownwards() {
        return layeredArchitecture()
                .consideringOnlyDependenciesInLayers()
                .layer("web")
                .definedBy("..web..")
                .layer("service")
                .definedBy("..service..")
                .layer("repository")
                .definedBy("..repository..")
                .layer("model")
                .definedBy("..model..")
                .whereLayer("web")
                .mayNotBeAccessedByAnyLayer()
                .whereLayer("service")
                .mayOnlyBeAccessedByLayers("web")
                .whereLayer("repository")
                .mayOnlyBeAccessedByLayers("service")
                .whereLayer("model")
                .mayOnlyBeAccessedByLayers("web", "service", "repository");
    }

    private static ArchRule modulesMeetOnlyInTheServices() {
        return classes().that().resideInAPackage(ROOT + ".*..").should(reachOtherModulesOnlyThroughTheirService());
    }

    // A table class is known by its package or by its mark, so one put into another package is seen too.
    private static ArchRule tableClassesChangeOnlyByNamedActions(String module) {
        return classes()
                .that()
                .resideInAPackage(module + ".model..")
                .or(JavaClass.Predicates.resideInAPackage(module + "..")
                        .and(annotatedWith(Entity.class)
                                .or(annotatedWith(Embeddable.class))
                                .or(annotatedWith(MappedSuperclass.class))))
                .should(haveNoSetterAndNoOpenField());
    }

    private static ArchCondition<JavaClass> haveNoSetterAndNoOpenField() {
        return new ArchCondition<>("have no public setter and no public field that can change, not even inherited") {
            @Override
            public void check(JavaClass table, ConditionEvents events) {
                for (JavaMethod method : table.getAllMethods()) {
                    if (method.getModifiers().contains(JavaModifier.PUBLIC)
                            && method.getName().matches("set([A-Z].*)?")) {
                        events.add(SimpleConditionEvent.violated(
                                table, table.getSimpleName() + " has the public setter " + method.getFullName()));
                    }
                }
                for (JavaField field : table.getAllFields()) {
                    Set<JavaModifier> modifiers = field.getModifiers();
                    if (modifiers.contains(JavaModifier.PUBLIC) && !modifiers.contains(JavaModifier.FINAL)) {
                        events.add(SimpleConditionEvent.violated(
                                table, table.getSimpleName() + " has the open field " + field.getFullName()));
                    }
                }
            }
        };
    }

    // A repository is known by its package, its parent or its mark, so one put into another package is seen too.
    private static ArchRule repositoriesDeleteNothing(String module) {
        return classes()
                .that()
                .resideInAPackage(module + ".repository..")
                .or(JavaClass.Predicates.resideInAPackage(module + "..")
                        .and(JavaClass.Predicates.assignableTo(Repository.class)
                                .or(metaAnnotatedWith(RepositoryDefinition.class))))
                .should(haveTheOneParentAndNoDeletion());
    }

    private static ArchCondition<JavaClass> haveTheOneParentAndNoDeletion() {
        return new ArchCondition<>("be interfaces with the one parent Repository and without a method that deletes") {
            @Override
            public void check(JavaClass repository, ConditionEvents events) {
                List<String> parents = repository.getRawInterfaces().stream()
                        .map(JavaClass::getName)
                        .toList();
                if (!repository.isInterface() || !parents.equals(List.of(Repository.class.getName()))) {
                    events.add(SimpleConditionEvent.violated(
                            repository, repository.getName() + " is not an interface with the one parent Repository"));
                }
                for (JavaMethod method : repository.getMethods()) {
                    if (deletes(method)) {
                        events.add(SimpleConditionEvent.violated(method, method.getFullName() + " deletes rows"));
                    } else if (hidesItsQuery(method)) {
                        events.add(SimpleConditionEvent.violated(
                                method, method.getFullName() + " does not show what its query does"));
                    }
                }
            }
        };
    }

    // The library deletes by the name of a method; a method with another name can do it by the text of its query.
    private static boolean deletes(JavaMethod method) {
        return DELETING_NAME.matcher(method.getName()).find()
                || DELETING_QUERY.matcher(textOfTheQuery(method)).find();
    }

    // The text of a query must stand on the method itself: not behind a name, in another mark or in the database.
    private static boolean hidesItsQuery(JavaMethod method) {
        boolean madeOfItsName = READING_OR_SAVING_NAME.matcher(method.getName()).find()
                && NOT_MADE_OF_A_NAME.stream().noneMatch(method::isMetaAnnotatedWith);
        return textOfTheQuery(method).isBlank() && !madeOfItsName;
    }

    private static String textOfTheQuery(JavaMethod method) {
        return method.getAnnotations().stream()
                .filter(annotation -> annotation.getRawType().isEquivalentTo(Query.class)
                        || annotation.getRawType().isEquivalentTo(NativeQuery.class))
                .flatMap(annotation -> annotation.get("value").stream())
                .map(Object::toString)
                .collect(Collectors.joining());
    }

    // The library runs a named query for a repository method of the same name, so none is declared at all.
    private static ArchRule namedQueriesAreNotDeclared(String module) {
        return classes().that().resideInAPackage(module + "..").should(declareNoNamedQuery());
    }

    private static ArchCondition<JavaClass> declareNoNamedQuery() {
        return new ArchCondition<>("declare no named query") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                for (JavaAnnotation<JavaClass> annotation : origin.getAnnotations()) {
                    String mark = annotation.getRawType().getSimpleName();
                    if (mark.matches("Named.*Quer(y|ies)")) {
                        events.add(SimpleConditionEvent.violated(origin, origin.getName() + " declares @" + mark));
                    }
                }
            }
        };
    }

    private static ArchRule onlyTheBodyValidatorCallsTheLibraryOfSchemas() {
        return noClasses()
                .that()
                .doNotHaveFullyQualifiedName(BodyValidator.class.getName())
                .should()
                .dependOnClassesThat()
                .resideInAPackage("com.networknt..");
    }

    // The classes inside the reader and the parser belong to them: they are what the library calls back.
    private static ArchRule onlyTheReaderOfPdfCallsItsLibrary() {
        return noClasses()
                .that()
                .doNotBelongToAnyOf(PdfBoxReader.class)
                .and()
                .haveNameNotMatching(NAME_OF_THE_PARSER_OF_PDF)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("org.apache.pdfbox..", "org.apache.fontbox..");
    }

    // A core gets the document and the words and asks nothing itself: no file, database, clock, thread or library.
    private static ArchRule aCoreOnlyComputes(String core) {
        DescribedPredicate<JavaClass> ofTheCore = resideInAPackage(core + "..");
        DescribedPredicate<JavaClass> ofTheCommonText = resideInAPackage(ROOT + ".common.text..");
        DescribedPredicate<JavaClass> recordOfTheReaderOfPdf =
                resideInAPackage(PdfBoxReader.class.getPackageName()).and(describe("are records", JavaClass::isRecord));
        DescribedPredicate<JavaClass> ofTheLanguage = resideInAnyPackage(
                        "java.util.function", "java.util.regex", "java.util.stream")
                .or(describe("hold or compute values", ArchitectureTest::isForACore));
        return classes()
                .that(ofTheCore)
                .should()
                .onlyDependOnClassesThat(
                        ofTheCore.or(ofTheCommonText).or(recordOfTheReaderOfPdf).or(ofTheLanguage));
    }

    private static boolean isForACore(JavaClass type) {
        return type.isPrimitive()
                || type.isArray()
                || (type.isAssignableTo(RuntimeException.class)
                        && resideInAnyPackage("java.lang", "java.util").test(type))
                || FOR_A_CORE.stream().anyMatch(type::isEquivalentTo);
    }

    private static ArchRule timeComesFromTheCommonClock() {
        return classes()
                .that()
                .doNotHaveFullyQualifiedName(ClockConfig.class.getName())
                .should(askOnlyAGivenClock());
    }

    private static ArchCondition<JavaClass> askOnlyAGivenClock() {
        return new ArchCondition<>("take the present moment only from a clock they were given") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                for (JavaCodeUnitAccess<?> use : origin.getCodeUnitAccessesFromSelf()) {
                    if (asksTheSystem(use.getTarget())) {
                        events.add(SimpleConditionEvent.violated(use, use.getDescription()));
                    }
                }
                for (JavaMember member : origin.getMembers()) {
                    if (TIME_SET_BY_A_LIBRARY.stream().anyMatch(member::isMetaAnnotatedWith)) {
                        events.add(SimpleConditionEvent.violated(
                                member, member.getFullName() + " gets its moment from a library or the database"));
                    }
                }
            }
        };
    }

    // System.nanoTime is free: it measures how long something took and does not say what time it is.
    private static boolean asksTheSystem(CodeUnitAccessTarget target) {
        List<JavaClass> parameters = target.getRawParameterTypes();
        boolean now = target.getOwner().getPackageName().startsWith("java.time")
                && NAMES_OF_THE_PRESENT.contains(target.getName())
                && parameters.stream().noneMatch(parameter -> parameter.isEquivalentTo(Clock.class));
        boolean created = target.getName().equals("<init>");
        boolean newDate = created && target.getOwner().isEquivalentTo(Date.class) && parameters.isEmpty();
        // Only the constructors with numbers are given a date; a time zone and a country leave the present one.
        boolean newCalendar = created
                && target.getOwner().isEquivalentTo(GregorianCalendar.class)
                && parameters.stream().noneMatch(parameter -> parameter.isEquivalentTo(int.class));
        return now
                || newDate
                || newCalendar
                || CLOCKS_OF_THE_SYSTEM.entrySet().stream()
                        .anyMatch(clock -> target.getOwner().isAssignableTo(clock.getKey())
                                && clock.getValue().contains(target.getName()));
    }

    // A method with any of these marks is an address, and the API description lists its refusals.
    private static ArchRule addressesNameTheirRefusals() {
        return methods()
                .that()
                .areAnnotatedWith(GetMapping.class)
                .or()
                .areAnnotatedWith(PostMapping.class)
                .or()
                .areAnnotatedWith(PutMapping.class)
                .or()
                .areAnnotatedWith(PatchMapping.class)
                .or()
                .areAnnotatedWith(DeleteMapping.class)
                .or()
                .areAnnotatedWith(RequestMapping.class)
                .should()
                .beAnnotatedWith(Refuses.class);
    }

    // A Pageable or a Sort of Spring decodes the value of sort once more; Spring fills them for all these methods.
    private static ArchRule addressesTakeNoPageOrOrderOfSpring() {
        return methods()
                .that()
                .areMetaAnnotatedWith(RequestMapping.class)
                .or()
                .areAnnotatedWith(ModelAttribute.class)
                .or()
                .areAnnotatedWith(InitBinder.class)
                .or()
                .areAnnotatedWith(ExceptionHandler.class)
                .should(takeNoPageOrOrderOfSpring());
    }

    private static ArchCondition<JavaMethod> takeNoPageOrOrderOfSpring() {
        return new ArchCondition<>("take neither a Pageable nor a Sort of Spring") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                for (JavaClass taken : method.getRawParameterTypes()) {
                    if (taken.isAssignableTo(Pageable.class) || taken.isAssignableTo(Sort.class)) {
                        events.add(SimpleConditionEvent.violated(
                                method, method.getFullName() + " takes a " + taken.getSimpleName() + " of Spring"));
                    }
                }
            }
        };
    }

    // Otherwise Spring learns that the client does not take the answer only after the change is made.
    private static ArchRule changesNameTheTypeOfTheirAnswer() {
        return methods().that().areMetaAnnotatedWith(RequestMapping.class).should(nameTheTypeOfTheAnswer());
    }

    private static ArchCondition<JavaMethod> nameTheTypeOfTheAnswer() {
        return new ArchCondition<>("name JSON as the type of an answer that has a body") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                Method address = method.reflect();
                RequestMapping mapping = Objects.requireNonNull(
                        AnnotatedElementUtils.findMergedAnnotation(address, RequestMapping.class));
                // Without a named method the address takes all of them.
                boolean changes = !List.of(mapping.method()).equals(List.of(RequestMethod.GET));
                String answer = address.getGenericReturnType().getTypeName();
                // Any type, or JSON among others, says no more to Spring than no type at all.
                boolean namesJson = List.of(mapping.produces()).equals(List.of(MediaType.APPLICATION_JSON_VALUE));
                if (changes && !WITHOUT_A_BODY.contains(answer) && !namesJson) {
                    events.add(SimpleConditionEvent.violated(
                            method, method.getFullName() + " does not name JSON as the type of its answer"));
                }
            }
        };
    }

    private static ArchRule addressesNameNoCommonRefusal() {
        return methods().that().areAnnotatedWith(Refuses.class).should(nameNoCommonRefusal());
    }

    private static ArchCondition<JavaMethod> nameNoCommonRefusal() {
        return new ArchCondition<>("name no refusal that the API description adds to every address") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                for (ErrorCode refusal :
                        method.getAnnotationOfType(Refuses.class).value()) {
                    if (ApiDescriptionCustomizer.COMMON_REFUSALS.contains(refusal)) {
                        events.add(SimpleConditionEvent.violated(
                                method, method.getFullName() + " names the common refusal " + refusal.getCode()));
                    }
                }
            }
        };
    }

    // The first half of the rule: nobody but the one place calls a method that changes the row.
    private static ArchRule changedOnlyBy(Class<?> onePlace, Class<?> row) {
        return methods()
                .that()
                .areDeclaredIn(row)
                .and()
                .arePublic()
                .and()
                .haveNameNotMatching(READING)
                .should(beUsedOnlyBy(onePlace, row));
    }

    // The same half for a row that one class creates and others change: a new row is nobody's change.
    private static ArchRule existingRowsChangedOnlyBy(List<Class<?>> places, Class<?> row) {
        List<Class<?>> allowed = new ArrayList<>(places);
        allowed.add(row);
        return methods()
                .that()
                .areDeclaredIn(row)
                .and()
                .arePublic()
                .and()
                .haveNameNotMatching(READING)
                .and(DescribedPredicate.not(DescribedPredicate.describe("create a row", ArchitectureTest::createsARow)))
                .should(beUsedOnlyBy(allowed.toArray(Class<?>[]::new)));
    }

    // Beside plain values a new row may be given the row it belongs to, which is a row of another table.
    private static boolean createsARow(JavaMethod method) {
        return method.getModifiers().contains(JavaModifier.STATIC)
                && method.getRawReturnType().equals(method.getOwner())
                && method.getRawParameterTypes().stream()
                        .allMatch(type -> isAPlainValue(type)
                                || type.isAnnotatedWith(Entity.class) && !type.equals(method.getOwner()));
    }

    // The ready condition of the library sees only calls, and a reference such as row::leave changes the row too.
    private static ArchCondition<JavaMethod> beUsedOnlyBy(Class<?>... places) {
        return new ArchCondition<>("be used only by " + Arrays.toString(places)) {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                for (JavaCodeUnitAccess<?> use : method.getAccessesToSelf()) {
                    if (!JavaClass.Predicates.belongToAnyOf(places).test(use.getOriginOwner())) {
                        events.add(SimpleConditionEvent.violated(use, use.getDescription()));
                    }
                }
            }
        };
    }

    // The second half: a method of the one place that changes the row takes every lock the change needs.
    private static ArchRule changesOnlyUnderTheLock(Class<?> onePlace, Class<?> row, Class<?>... stores) {
        return methods().that().areDeclaredIn(onePlace).should(lockTheRowsTheyChange(row, List.of(stores)));
    }

    private static ArchCondition<JavaMethod> lockTheRowsTheyChange(Class<?> row, List<Class<?>> stores) {
        return new ArchCondition<>("lock the rows they change") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                boolean changes = usesOf(method).stream()
                        .anyMatch(use ->
                                use.owner().isEquivalentTo(row) && !use.name().matches(READING) && !creates(use));
                if (!changes) {
                    return;
                }
                Set<String> locked = new HashSet<>();
                collectLocks(method, stores, new HashSet<>(), locked);
                for (Class<?> store : stores) {
                    if (!locked.contains(store.getName())) {
                        events.add(SimpleConditionEvent.violated(
                                method,
                                method.getFullName() + " changes the row without the lock of "
                                        + store.getSimpleName()));
                    }
                }
            }
        };
    }

    // A new row has no lock to take: a static method of the row that is given only plain values can but create one.
    private static boolean creates(Use use) {
        // None is found when the method comes from a parent of the row: whatever it does, it does to a row that exists.
        return methodOf(use)
                .filter(method -> method.getModifiers().contains(JavaModifier.STATIC)
                        && method.getRawParameterTypes().stream().allMatch(ArchitectureTest::isAPlainValue))
                .isPresent();
    }

    // By the types too: a class may have several methods of one name.
    private static Optional<JavaMethod> methodOf(Use use) {
        return use.owner().tryGetMethod(use.name(), use.parameterTypes());
    }

    private static boolean isAPlainValue(JavaClass type) {
        return type.isPrimitive()
                || type.isEnum()
                || type.isAssignableTo(Number.class)
                || type.isEquivalentTo(String.class)
                || type.isEquivalentTo(Instant.class);
    }

    // By its store and by the number it is given: any class may have a method of this name.
    private static boolean isTheLock(Use use, List<Class<?>> stores) {
        return use.name().equals(LOCK)
                && NUMBER_OF_A_ROW.contains(List.of(use.parameterTypes()))
                && stores.stream().anyMatch(use.owner()::isEquivalentTo);
    }

    // Which row is locked the rule cannot see: that is checked by the tests with the database.
    private static void collectLocks(
            JavaMethod method, List<Class<?>> stores, Set<JavaMethod> seen, Set<String> locked) {
        if (!seen.add(method)) {
            return;
        }
        for (Use use : usesOf(method)) {
            if (isTheLock(use, stores)) {
                locked.add(use.owner().getName());
            } else if (use.owner().equals(method.getOwner())) {
                methodOf(use).ifPresent(own -> collectLocks(own, stores, seen, locked));
            }
        }
    }

    // A reference to a method, such as links::lockById, counts as a call: the method runs all the same.
    private static List<Use> usesOf(JavaMethod method) {
        List<Use> uses = new ArrayList<>();
        method.getMethodCallsFromSelf().forEach(call -> uses.add(useOf(call.getTarget())));
        method.getMethodReferencesFromSelf().forEach(reference -> uses.add(useOf(reference.getTarget())));
        return uses;
    }

    private static Use useOf(CodeUnitAccessTarget target) {
        return new Use(target.getName(), target.getOwner(), namesOf(target.getRawParameterTypes()));
    }

    private static String[] namesOf(List<JavaClass> types) {
        return types.stream().map(JavaClass::getName).toArray(String[]::new);
    }

    private record Use(String name, JavaClass owner, String... parameterTypes) {}

    private static String moduleOf(JavaClass javaClass) {
        String name = javaClass.getPackageName();
        return name.startsWith(ROOT + ".") ? name.substring(ROOT.length() + 1).split("\\.")[0] : null;
    }

    private static ArchCondition<JavaClass> reachOtherModulesOnlyThroughTheirService() {
        return new ArchCondition<>("reach other modules only through their service") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                String module = moduleOf(origin);
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    String other = moduleOf(dependency.getTargetClass());
                    if (other == null || other.equals(module) || other.equals("common")) {
                        continue;
                    }
                    String servicePackage = ROOT + "." + other + ".service";
                    String target = dependency.getTargetClass().getPackageName();
                    // The package itself or one inside it: a neighbour such as "serviceinternal" does not count.
                    boolean throughService = target.equals(servicePackage) || target.startsWith(servicePackage + ".");
                    if (module.equals("common") || !throughService) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static ArchCondition<JavaMethod> notReturnTableClasses() {
        return new ArchCondition<>("not return table classes") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                for (JavaClass type : method.getReturnType().getAllInvolvedRawTypes()) {
                    // The mark of a table class, not its package: the class may lie in any package.
                    if (type.isAnnotatedWith(Entity.class)) {
                        events.add(SimpleConditionEvent.violated(
                                method, method.getFullName() + " returns the table class " + type.getName()));
                    }
                }
            }
        };
    }
}
