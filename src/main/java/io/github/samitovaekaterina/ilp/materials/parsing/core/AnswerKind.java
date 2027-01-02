package io.github.samitovaekaterina.ilp.materials.parsing.core;

/** What an answer of the key gives for its item. */
enum AnswerKind {
    OPTION_LABEL,
    PAIRS,
    FRAGMENT_AND_CORRECTION,
    WORD_PER_GAP,
    MARKED_FRAGMENTS,
    SENTENCE_PER_ITEM,
    NO_KEY,
    UNKNOWN
}
