package io.github.samitovaekaterina.ilp.oneplaceexample;

/** The store of the example rows: one of its readings locks the row, the other does not. */
public class ExampleRows {

    private final ExampleRow row = new ExampleRow();

    public ExampleRow lockById(long id) {
        return row;
    }

    public ExampleRow findById(long id) {
        return row;
    }
}
