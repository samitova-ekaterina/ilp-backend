package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.function.BooleanSupplier;

/** The time given for the parsing ended before the parsing itself. */
public class ParsingTimeExceededException extends RuntimeException {

    public ParsingTimeExceededException() {
        super("The time for parsing the document is over");
    }

    static void throwUnless(BooleanSupplier timeIsLeft) {
        if (!timeIsLeft.getAsBoolean()) {
            throw new ParsingTimeExceededException();
        }
    }
}
