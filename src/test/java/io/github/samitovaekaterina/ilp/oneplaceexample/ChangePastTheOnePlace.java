package io.github.samitovaekaterina.ilp.oneplaceexample;

/** Changes an example row itself, though it is not the one place: the rule must name this class. */
public class ChangePastTheOnePlace {

    public String rename(ExampleRow row) {
        row.changeName("changed past the one place");
        // Reading is free for everyone.
        return row.isNamed() ? row.getName() : "";
    }
}
