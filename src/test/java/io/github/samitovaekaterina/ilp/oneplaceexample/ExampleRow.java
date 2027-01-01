package io.github.samitovaekaterina.ilp.oneplaceexample;

import io.github.samitovaekaterina.tableexample.module.model.LinkedTable;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** A row of a table for the example ArchitectureTest tries its rule of one place on. */
public class ExampleRow extends ExampleParent {

    private String name;

    public static ExampleRow named(String name) {
        ExampleRow row = new ExampleRow();
        row.name = name;
        return row;
    }

    public static ExampleRow ofEveryPlainValue(int number, Long wrapped, String name, Instant moment, TimeUnit word) {
        return named(name + number + wrapped + moment + word);
    }

    public static ExampleRow ofAnOwner(LinkedTable owner, String name) {
        return named(name + owner);
    }

    public static void clear(Object row) {
        ((ExampleRow) row).name = null;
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

    // A new row with the name of the change below: the rule must allow this one and go on seeing that change.
    public static ExampleRow changeName(String first, String second) {
        return named(first + second);
    }

    public void changeName(String name) {
        this.name = name;
    }

    public ExampleRow withoutAName() {
        name = null;
        return this;
    }
}
