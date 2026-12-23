package io.github.samitovaekaterina.ilp.reference.model;

import jakarta.persistence.EnumeratedValue;

/** What a word of a document tells the parsing; the word of the purpose is its value in the database. */
public enum RecognitionPurpose {
    EXERCISE_START("exercise_start"),
    ANSWER_KEY_START("answer_key_start"),
    EXAMPLE_WORD("example_word"),
    EXAMPLE_PHRASE("example_phrase"),
    ALTERNATIVE_ANSWER("alternative_answer"),
    BANK_WORD_REPEAT("bank_word_repeat"),
    EXERCISE_REFERENCE("exercise_reference"),
    PICTURE("picture"),
    SUPPORT_TEXT("support_text"),
    SUPPORT_VIDEO("support_video"),
    SUPPORT_AUDIO("support_audio"),
    SCALE_NAMED("scale_named"),
    GRAMMAR_CONSTRUCTION("grammar_construction");

    @EnumeratedValue
    private final String word;

    RecognitionPurpose(String word) {
        this.word = word;
    }

    public String getWord() {
        return word;
    }
}
