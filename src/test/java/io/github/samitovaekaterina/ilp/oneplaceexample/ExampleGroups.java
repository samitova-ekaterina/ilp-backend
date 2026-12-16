package io.github.samitovaekaterina.ilp.oneplaceexample;

/** The store of the example groups: its reading locks the group. */
public class ExampleGroups {

    public long lockById(long id) {
        return id;
    }
}
