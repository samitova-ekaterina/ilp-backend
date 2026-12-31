package io.github.samitovaekaterina.ilp.materials.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.materials.service.ExerciseForScales.Item;
import io.github.samitovaekaterina.ilp.reference.TestScales;
import io.github.samitovaekaterina.ilp.reference.service.ScaleInfo;
import io.github.samitovaekaterina.ilp.reference.service.ScaleWords;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ExerciseScaleRuleTest {

    // A type that gives two scales and no grammar, so what the words add or take away is seen on it.
    private static final String TYPED_GAPS = "gap_bank_typed";

    // The last column is what the same words give on a type without grammar.
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            inline_choice | Gerund or Infinitive? | Complete the sentences below with a gerund or infinitive. Use the tables from the gerund and infinitive sections to guide you. | grammar vocabulary | grammar vocabulary writing
            single_choice | Inseparable Phrasal Verbs Meaning Practice in Context | Read the sentences and determine which phrasal verb would be the most appropriate considering its meaning. | grammar vocabulary | grammar vocabulary writing
            matching | Meaning Practice | Match the phrasal verb to its meaning. | grammar vocabulary | grammar vocabulary writing
            find_and_correct | Correcting Errors | All of the following sentences contain a mistake. Find the mistakes, highlight and correct them. The first one is done for you as an example. | grammar writing | vocabulary writing
            sentence_transformation | | Change the following sentences to the Past Tense Negative, please. | grammar writing | grammar vocabulary writing
            gap_no_bank | | Fill in the blanks with the correct form of whose or who’s, please. | grammar vocabulary writing | grammar vocabulary writing
            gap_no_bank | | Fill in the blanks with simple present tense verbs, please. | grammar vocabulary writing | grammar vocabulary writing
            gap_bank | Fill in the Blank | Read the sentences from the story. Can you fill in the blanks with the correct AWL vocabulary word without looking back at the story? | vocabulary | vocabulary
            """)
    void theEightExercisesOfTheFileThatChecksParsingGetTheAcceptedScales(
            String type, String title, String instruction, String accepted, String onATypeWithoutGrammar) {
        assertThat(scales(type, title, instruction)).isEqualTo(accepted);
        assertThat(scales(TYPED_GAPS, title, instruction)).isEqualTo(onATypeWithoutGrammar);
    }

    @Test
    void aNamedScaleWinsOverTheTypeOverANamedConstructionAndOverAChangedForm() {
        assertThat(scales(TYPED_GAPS, null, "Practise the new vocabulary.")).isEqualTo("vocabulary");
        assertThat(scales(TYPED_GAPS, null, "Use the correct form of the VOCABULARY words."))
                .isEqualTo("vocabulary");
        assertThat(scales(TYPED_GAPS, "Spelling", "Fill in the gaps.")).isEqualTo("writing");
        // A scale the type itself does not give.
        assertThat(scales("spoken_answer", null, "Grammar: read the sentences aloud."))
                .isEqualTo("grammar");
        assertThat(scales(exercise(
                        TYPED_GAPS,
                        null,
                        "Vocabulary in use.",
                        List.of("like"),
                        item("My son ___ (like) it.", "likes"))))
                .isEqualTo("vocabulary");
    }

    @Test
    void twoNamedScalesBothStayAndTwoNamesOfOneScaleGiveItOnce() {
        assertThat(scales("single_choice", null, "Check your grammar and spelling."))
                .isEqualTo("grammar writing");
        assertThat(scales("single_choice", "Pronunciation", "Speaking practice."))
                .isEqualTo("speech");
        assertThat(scales("single_choice", "Vocabulary", "Now the writing.")).isEqualTo("vocabulary writing");
    }

    @Test
    void anAnswerOfTheKeyThatIsNoWordOfTheBankAddsGrammar() {
        List<String> bank = List.of("like", "Who’s", "ice cream");

        assertThat(scales(exercise("gap_bank", null, "Fill in.", bank, item("My son ___ it.", "likes"))))
                .isEqualTo("grammar vocabulary");
        assertThat(scales(exercise("gap_bank", null, "Fill in.", bank, item("We ___ it.", "LIKE"))))
                .isEqualTo("vocabulary");
        assertThat(scales(exercise("gap_bank", null, "Fill in.", bank, item("___ there?", "who's"))))
                .isEqualTo("vocabulary");
        assertThat(scales(exercise("gap_bank", null, "Fill in.", bank, item("I want ___.", "Ice-cream"))))
                .isEqualTo("vocabulary");
        // Half of a word of the bank is not that word, and two words of the bank are not one of them.
        assertThat(scales(exercise("gap_bank", null, "Fill in.", bank, item("I want ___.", "cream"))))
                .isEqualTo("grammar vocabulary");
        assertThat(scales(exercise("gap_bank", null, "Fill in.", bank, item("___ ice cream?", "like who's"))))
                .isEqualTo("grammar vocabulary");
    }

    @Test
    void oneAcceptedAnswerFromTheBankIsEnoughAndOneChangedPlaceIsEnoughToo() {
        List<String> bank = List.of("like", "play");
        Item bothAccepted = new Item("My sons ___ it.", List.of(List.of("liked", "like")));
        Item theSecondPlaceIsChanged = new Item("We ___ and he ___.", List.of(List.of("play"), List.of("plays")));

        assertThat(scales(exercise("gap_bank", null, "Fill in.", bank, bothAccepted)))
                .isEqualTo("vocabulary");
        assertThat(scales(
                        exercise("gap_bank", null, "Fill in.", bank, item("We ___.", "play"), theSecondPlaceIsChanged)))
                .isEqualTo("grammar vocabulary");
    }

    @Test
    void aPlaceWithoutAnAnswerOfTheKeyTellsNothing() {
        List<String> bank = List.of("like", "play");
        Item noKey = new Item("My son ___ (like) it.", List.of(List.of()));
        Item noPlace = new Item("My son ___ (like) it.", List.of());
        Item onlySigns = new Item("My son ___ (like) it.", List.of(List.of("...", " ")));

        assertThat(scales(exercise("gap_bank", null, "Fill in.", bank, noKey, noPlace, onlySigns)))
                .isEqualTo("vocabulary");
        // Without a bank and without a hint an answer has nothing to differ from.
        assertThat(scales(exercise("gap_no_bank", null, "Fill in.", List.of(), item("My son ___ it.", "likes"))))
                .isEqualTo("vocabulary writing");
        assertThat(scales(
                        exercise("gap_no_bank", null, "Fill in.", List.of("...", ""), item("My son ___ it.", "likes"))))
                .isEqualTo("vocabulary writing");
    }

    @Test
    void anAnswerThatDiffersFromTheHintInBracketsAddsGrammar() {
        assertThat(withAHint("My son ___ (like) to play music.", "likes")).isEqualTo("grammar vocabulary writing");
        assertThat(withAHint("My sons ___ (LIKE) to play music.", "like")).isEqualTo("vocabulary writing");
        assertThat(withAHint("He ___ (not / go) there.", "didn't go")).isEqualTo("grammar vocabulary writing");
        assertThat(withAHint("He wants ___ (go) there.", "to go")).isEqualTo("grammar vocabulary writing");
        // An answer chosen from the brackets is not a changed form.
        assertThat(withAHint("It is ___ (big / small).", "big")).isEqualTo("vocabulary writing");
        assertThat(withAHint("It is ___ (not big, small).", "not small")).isEqualTo("vocabulary writing");
        assertThat(withAHint("She ___ (be) here and they ___ (go) there.", "go"))
                .isEqualTo("vocabulary writing");
        assertThat(withAHint("She ___ (be) here and they ___ (go) there.", "goes"))
                .isEqualTo("grammar vocabulary writing");
    }

    @ParameterizedTest
    @ValueSource(strings = {"(like)", "（like）", "﹙like﹚", "⁽like⁾", "₍like₎", "︵like︶", "（like)", "(like）", "(ｌｉｋｅ)"})
    void aHintIsReadInBracketsOfAnyFormOfTheRoundOnes(String hint) {
        assertThat(withAHint("He ___ " + hint + ".", "likes")).isEqualTo("grammar vocabulary writing");
        assertThat(withAHint("He ___ " + hint + ".", "like")).isEqualTo("vocabulary writing");
        assertThat(ExerciseScaleRule.isNotFromTheHint(item("He ___ " + hint + ".", "likes")))
                .isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"（1）", "⑴", "（b）", "⒝", "（like", "like）", "）like（", "【like】", "［like］"})
    void bracketsOfAnotherFormHintNothingWhereTheRoundOnesWouldNot(String label) {
        assertThat(withAHint("He ___ " + label + ".", "likes")).isEqualTo("vocabulary writing");
    }

    @Test
    void onlyTheBracketsAreReadInAnotherFormAndTheRestOfATaskIsReadAsItStands() {
        // A number written as one character with brackets of its own stays a word inside the hint.
        assertThat(withAHint("He ___ (like ⑴).", "likes")).isEqualTo("grammar vocabulary writing");
        assertThat(withAHint("He ___ (⑴ like).", "like")).isEqualTo("vocabulary writing");
        assertThat(withAHint("He ___ （go ⒜ / come ⒝）.", "went")).isEqualTo("grammar vocabulary writing");
        // One character that holds a word in brackets is no pair of brackets.
        assertThat(withAHint("He ㈝ ___ it.", "likes")).isEqualTo("vocabulary writing");
    }

    @Test
    void whetherATaskAsksForAFormIsToldForOneTaskToo() {
        assertThat(ExerciseScaleRule.isNotFromTheHint(item("My son ___ (like) to play music.", "likes")))
                .isTrue();
        assertThat(ExerciseScaleRule.isNotFromTheHint(item("My sons ___ (like) to play music.", "Like")))
                .isFalse();
        assertThat(ExerciseScaleRule.isNotFromTheHint(item("My son ___ to play music.", "likes")))
                .isFalse();
        assertThat(ExerciseScaleRule.isNotFromTheHint(new Item("My son ___ (like) it.", List.of(List.of()))))
                .isFalse();
    }

    @Test
    void aHintBelongsToItsOwnTaskAndBracketsOfTheInstructionHintNothing() {
        Item withoutAHint = item("He ___ it.", "likes");
        Item withItsOwnHint = item("They (like) it and we ___ it too.", "like");

        assertThat(scales(exercise("gap_no_bank", null, "Fill in.", List.of(), withoutAHint, withItsOwnHint)))
                .isEqualTo("vocabulary writing");
        assertThat(scales(exercise("gap_no_bank", null, "Fill in the gaps (like this).", List.of(), withoutAHint)))
                .isEqualTo("vocabulary writing");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "(1)",
                "(12)",
                "(a)",
                "(B)",
                "(1a)",
                "( 2b )",
                "(Q1)",
                "(12ab)",
                "(iv)",
                "(XII)",
                "(i, ii)",
                "(б)",
                "(１)",
                "(١)",
                "(.)",
                "(+)",
                "(1 a)",
                "(1939-1945)",
                "(1-2)",
                "(3.5)",
                "(10:30)",
                "(½)"
            })
    void bracketsWithoutAWordHintNothing(String label) {
        Item numbered = new Item("Yesterday I " + label + " ___ to the cinema.", List.of(List.of("went")));

        assertThat(scales(exercise("gap_bank", null, "Complete the text.", List.of("went", "saw"), numbered)))
                .isEqualTo("vocabulary");
        assertThat(ExerciseScaleRule.isNotFromTheHint(numbered)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "(go)",
                "(ab)",
                "(mix)",
                "(vim)",
                "(ⓖⓞ)",
                "(идти)",
                "(1 go)",
                "(go 2)",
                "(a / an)",
                "(q\u0303o)",
                "(1) ___ (go)"
            })
    void bracketsWithAWordAreAHint(String hint) {
        assertThat(withAHint("He " + hint + " ___ there.", "went")).isEqualTo("grammar vocabulary writing");
    }

    @Test
    void everyWordOfAHintCountsWhenAnAnswerIsComparedWithIt() {
        // The article of one letter is no hint alone, but beside a word it is a part of the hint.
        assertThat(withAHint("It is ___ (a / an) apple.", "a")).isEqualTo("vocabulary writing");
        assertThat(withAHint("It is ___ (a / an) apple.", "the")).isEqualTo("grammar vocabulary writing");
        assertThat(withAHint("Gap (2) is ___ (go 2).", "2")).isEqualTo("vocabulary writing");
    }

    @Test
    void aNumberOfAGapBesideAHintLeavesTheHint() {
        assertThat(withAHint("He (1) ___ (go) there.", "goes")).isEqualTo("grammar vocabulary writing");
        assertThat(withAHint("He (1) ___ (go) there.", "go")).isEqualTo("vocabulary writing");
    }

    @Test
    void bracketsWithoutAWordOrWithoutAnEndAreNoHint() {
        assertThat(withAHint("My son ___ () to play music.", "likes")).isEqualTo("vocabulary writing");
        assertThat(withAHint("My son ___ (...) to play music.", "likes")).isEqualTo("vocabulary writing");
        assertThat(withAHint("My son ___ (like to play music.", "likes")).isEqualTo("vocabulary writing");
        assertThat(withAHint("My son ___ like) to play music.", "likes")).isEqualTo("vocabulary writing");
    }

    @Test
    void withoutAnyWordOfTheScalesTheTypeGivesItsScales() {
        for (String type : TestScales.SCALES_OF_TYPES.keySet()) {
            assertThat(ExerciseScaleRule.scalesOf(
                            exercise(type, "Practice", "Do the task, please.", List.of()), reference(type, english())))
                    .as(type)
                    .isEqualTo(TestScales.scalesOfType(type));
        }
    }

    @Test
    void aConstructionNamedOnlyInTheTitleAddsGrammar() {
        assertThat(scales("single_choice", "Gerund or Infinitive?", "Choose the right option."))
                .isEqualTo("grammar vocabulary");
        assertThat(scales("single_choice", "Choose the right option.", "Gerund or Infinitive?"))
                .isEqualTo("grammar vocabulary");
        assertThat(scales("single_choice", null, "Choose the right option.")).isEqualTo("vocabulary");
    }

    @Test
    void aPhraseDoesNotBeginInTheTitleAndEndInTheInstruction() {
        assertThat(scales("single_choice", "Question", "Form the sentences.")).isEqualTo("vocabulary");
        assertThat(scales("single_choice", null, "Question form: make the sentences."))
                .isEqualTo("grammar vocabulary");
    }

    @Test
    void aWordIsFoundOnlyAsAWholeWord() {
        assertThat(scales("single_choice", "Proverbs", "A grammarian reads the informal adverbials."))
                .isEqualTo("vocabulary");
        assertThat(scales("single_choice", null, "Find the ADVERB.")).isEqualTo("grammar vocabulary");
    }

    @Test
    void whenWordsAreMarkedInTheTextAGrammaticalWordReplacesVocabulary() {
        assertThat(scales("mark_in_text", null, "Underline the verbs.")).isEqualTo("grammar");
        assertThat(scales("mark_in_text", null, "Underline the verbs and adverbs of manner."))
                .isEqualTo("grammar");
        assertThat(scales("mark_in_text", null, "Underline the words that can be a verb."))
                .isEqualTo("grammar");
        assertThat(scales("mark_in_text", "Prepositions", "Circle them.")).isEqualTo("grammar");
        assertThat(scales("mark_in_text", null, "Circle the synonym of the word in bold."))
                .isEqualTo("vocabulary");
    }

    @Test
    void whenWordsAreMarkedInTheTextOnlyTheWordsDecideAndANamedScaleStillWins() {
        assertThat(scales(exercise(
                        "mark_in_text", null, "Circle the right word.", List.of("go"), item("He ___ (go).", "goes"))))
                .isEqualTo("vocabulary");
        assertThat(scales("mark_in_text", null, "Circle the vocabulary words among the verbs."))
                .isEqualTo("vocabulary");
        assertThat(scales("mark_in_text", null, "Highlight the spelling mistakes."))
                .isEqualTo("writing");
    }

    @Test
    void whenWordsAreMarkedInTheTextTwoNamedScalesBothStayAsInEveryType() {
        // Only so does this type get grammar and vocabulary together: the book itself names both.
        assertThat(scales("mark_in_text", "Grammar and Vocabulary", "Underline the verbs."))
                .isEqualTo("grammar vocabulary");
        assertThat(scales("mark_in_text", null, "Check your grammar and vocabulary: circle the verbs."))
                .isEqualTo("grammar vocabulary");
        assertThat(scales("mark_in_text", "Vocabulary", "Underline the verbs.")).isEqualTo("vocabulary");
        assertThat(scales("mark_in_text", "Grammar", "Circle the synonyms.")).isEqualTo("grammar");
    }

    @Test
    void theWordsAddedLaterToTheListOfConstructionsAddGrammar() {
        assertThat(scales("gap_bank", null, "Use the possessive.")).isEqualTo("grammar vocabulary");
        assertThat(scales("gap_bank", null, "Change the sentences into indirect speech."))
                .isEqualTo("grammar vocabulary");
        assertThat(scales("gap_bank", null, "Make Yes/No questions.")).isEqualTo("grammar vocabulary");
        assertThat(scales("gap_bank", null, "Write WH-questions.")).isEqualTo("grammar vocabulary");
        assertThat(scales("gap_bank", null, "Answer the questions.")).isEqualTo("vocabulary");
        assertThat(scales("matching", null, "Match the phrasal verb to its meaning."))
                .isEqualTo("grammar vocabulary");
    }

    @Test
    void aLanguageWithoutWordsGetsTheScalesOfTheTypeAndStillSeesAChangedForm() {
        ExerciseForScales named = exercise("gap_no_bank", "Grammar", "Use the correct form of the verb.", List.of());
        ExerciseForScales changed = exercise(
                "gap_no_bank", null, "Поставьте слово в нужную форму.", List.of(), item("Я ___ (идти).", "иду"));

        assertThat(codes(ExerciseScaleRule.scalesOf(named, reference("gap_no_bank", TestScales.noWords()))))
                .isEqualTo("vocabulary writing");
        assertThat(codes(ExerciseScaleRule.scalesOf(changed, reference("gap_no_bank", TestScales.noWords()))))
                .isEqualTo("grammar vocabulary writing");
    }

    @Test
    void aTypeThatGivesNoScaleIsRefused() {
        ScaleReference noScales = new ScaleReference(TestScales.allScales(), Set.of(), english());

        assertThatThrownBy(() -> ExerciseScaleRule.scalesOf(
                        exercise("riddle", null, "Check your grammar.", List.of()), noScales))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The type of the exercise gives no scale: riddle");
    }

    @Test
    void scalesWithoutGrammarAreRefusedOnlyWhenGrammarIsToBeGiven() {
        List<ScaleInfo> noGrammar = List.of(TestScales.info("vocabulary"), TestScales.info("writing"));
        ScaleReference reference = new ScaleReference(noGrammar, TestScales.scalesOfType("gap_bank"), english());

        assertThat(codes(ExerciseScaleRule.scalesOf(exercise("gap_bank", null, "Fill in.", List.of()), reference)))
                .isEqualTo("vocabulary");
        assertThatThrownBy(() ->
                        ExerciseScaleRule.scalesOf(exercise("gap_bank", null, "Use the plural.", List.of()), reference))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The scales have no grammar");
    }

    @Test
    void whatWasGivenIsCopied() {
        List<String> answers = new ArrayList<>(List.of("like"));
        List<Item> items = new ArrayList<>(List.of(new Item("My sons ___ it.", List.of(answers))));
        List<String> bank = new ArrayList<>(List.of("like"));
        ExerciseForScales exercise = new ExerciseForScales("gap_bank", null, "Fill in.", items, bank);
        List<ScaleInfo> all = new ArrayList<>(TestScales.allScales());
        Set<ScaleInfo> ofType = new HashSet<>(TestScales.scalesOfType("gap_bank"));
        ScaleReference reference = new ScaleReference(all, ofType, english());
        ExerciseForScales changedForm = exercise("gap_bank", null, "Fill in.", List.of("go"), item("He ___.", "goes"));

        // Each change alone would add grammar, change the scales of the type or leave the scales without grammar.
        answers.set(0, "likes");
        items.add(item("He ___ (go).", "goes"));
        bank.set(0, "play");
        ofType.add(TestScales.info("speech"));
        all.clear();

        assertThat(codes(ExerciseScaleRule.scalesOf(exercise, reference))).isEqualTo("vocabulary");
        assertThat(codes(ExerciseScaleRule.scalesOf(changedForm, reference))).isEqualTo("grammar vocabulary");
    }

    @Test
    void whatTheRuleReadsIsGivenInFull() {
        List<Item> none = List.of();

        assertThatThrownBy(() -> new ExerciseForScales("gap_bank", null, null, none, List.of()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Item(null, List.of())).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ScaleReference(TestScales.allScales(), Set.of(), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void theResultCannotBeChanged() {
        ExerciseForScales exercise = exercise("gap_bank", null, "Fill in.", List.of());

        assertThat(ExerciseScaleRule.scalesOf(exercise, reference("gap_bank", english())))
                .isUnmodifiable();
        assertThat(ExerciseScaleRule.scalesOf(
                        exercise("gap_bank", null, "Use the plural.", List.of()), reference("gap_bank", english())))
                .isUnmodifiable();
        assertThat(ExerciseScaleRule.scalesOf(
                        exercise("mark_in_text", null, "Use the plural.", List.of()),
                        reference("mark_in_text", english())))
                .isUnmodifiable();
    }

    @Test
    void theCodesTheRuleKnowsAreThoseOfTheCatalogue() {
        assertThat(TestScales.allScales()).extracting(ScaleInfo::code).contains(ExerciseScaleRule.GRAMMAR);
        assertThat(TestScales.SCALES_OF_TYPES.get(ExerciseScaleRule.MARK_IN_TEXT))
                .containsExactly("vocabulary");
    }

    private static String withAHint(String text, String answer) {
        return scales(exercise("gap_no_bank", null, "Fill in the gaps.", List.of(), item(text, answer)));
    }

    private static String scales(String type, String title, String instruction) {
        return scales(exercise(type, title, instruction, List.of()));
    }

    private static String scales(ExerciseForScales exercise) {
        return codes(ExerciseScaleRule.scalesOf(exercise, reference(exercise.typeCode(), english())));
    }

    // The codes in the order of the alphabet, so a failure names the scales.
    private static String codes(Set<ScaleInfo> scales) {
        return scales.stream().map(ScaleInfo::code).sorted().collect(Collectors.joining(" "));
    }

    private static ExerciseForScales exercise(
            String type, String title, String instruction, List<String> bank, Item... items) {
        return new ExerciseForScales(type, title, instruction, List.of(items), bank);
    }

    private static Item item(String text, String answer) {
        return new Item(text, List.of(List.of(answer)));
    }

    private static ScaleReference reference(String type, ScaleWords words) {
        return new ScaleReference(TestScales.allScales(), TestScales.scalesOfType(type), words);
    }

    private static ScaleWords english() {
        return TestScales.englishWords();
    }
}
