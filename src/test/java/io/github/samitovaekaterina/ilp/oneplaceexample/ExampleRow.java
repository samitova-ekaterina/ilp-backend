package io.github.samitovaekaterina.ilp.oneplaceexample;

/** A row of a table for the example ArchitectureTest tries its rule of one place on. */
public class ExampleRow {

    private String name;

    public String getName() {
        return name;
    }

    public boolean isNamed() {
        return name != null;
    }

    public void changeName(String name) {
        this.name = name;
    }
}
