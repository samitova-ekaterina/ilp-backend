package io.github.samitovaekaterina.ilp.oneplaceexample;

/** A membership row for the example: its change needs the lock of a group and the lock of a row. */
public class ExampleMembership {

    private boolean left;

    public boolean isLeft() {
        return left;
    }

    public void leave() {
        left = true;
    }
}
