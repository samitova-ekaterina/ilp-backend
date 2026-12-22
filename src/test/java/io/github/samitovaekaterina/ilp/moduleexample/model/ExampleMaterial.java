package io.github.samitovaekaterina.ilp.moduleexample.model;

/** A table class of the example module: the setter and the open field break the rule, the action keeps it. */
// The open field is the mistake the rule must name.
@SuppressWarnings("java:S1104")
public class ExampleMaterial {

    public String openNote;

    private String name;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void rename(String newName) {
        this.name = newName;
    }

    public void settle() {
        this.name = "settled";
    }
}
