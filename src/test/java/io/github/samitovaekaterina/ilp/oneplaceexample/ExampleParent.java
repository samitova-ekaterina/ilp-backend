package io.github.samitovaekaterina.ilp.oneplaceexample;

/** The parent of an example row: its method changes the row though the class of the row does not name it. */
public class ExampleParent {

    private int version;

    public int getVersion() {
        return version;
    }

    public void touch() {
        version++;
    }
}
