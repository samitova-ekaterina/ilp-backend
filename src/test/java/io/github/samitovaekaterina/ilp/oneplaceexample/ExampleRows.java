package io.github.samitovaekaterina.ilp.oneplaceexample;

/** The store of the example rows: one of its readings locks the row, the other does not. */
public class ExampleRows {

    private final ExampleRow row = new ExampleRow();

    public ExampleRow lockById(long id) {
        return row;
    }

    // Only the name is the same: this one searches by a text and locks nothing.
    public ExampleRow lockById(String wanted) {
        return findById(wanted.length());
    }

    public ExampleRow findById(long id) {
        return row;
    }
}
