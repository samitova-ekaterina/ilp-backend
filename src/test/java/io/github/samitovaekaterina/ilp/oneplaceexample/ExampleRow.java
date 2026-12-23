package io.github.samitovaekaterina.ilp.oneplaceexample;

import java.util.List;

/** A row of a table for the example ArchitectureTest tries its rule of one place on. */
public class ExampleRow {

    private String name;

    public static ExampleRow named(String name) {
        ExampleRow row = new ExampleRow();
        row.name = name;
        return row;
    }

    public static ExampleRow renamed(ExampleRow row, String name) {
        row.name = name;
        return row;
    }

    public static void renameAll(List<ExampleRow> rows, String name) {
        rows.forEach(row -> row.name = name);
    }

    public String getName() {
        return name;
    }

    public boolean isNamed() {
        return name != null;
    }

    public void changeName(String name) {
        this.name = name;
    }

    public ExampleRow withoutAName() {
        name = null;
        return this;
    }
}
