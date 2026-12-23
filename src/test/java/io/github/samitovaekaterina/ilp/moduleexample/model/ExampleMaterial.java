package io.github.samitovaekaterina.ilp.moduleexample.model;

import jakarta.persistence.NamedNativeQuery;
import jakarta.persistence.NamedQuery;

/** A table class of the example module: a setter, an open field and two named queries break the rules. */
// The open field is the mistake the rule must name.
@SuppressWarnings("java:S1104")
@NamedQuery(name = "ExampleMaterial.sweep", query = "DELETE FROM ExampleMaterial m WHERE m.name = :name")
@NamedNativeQuery(name = "ExampleMaterial.newest", query = "SELECT * FROM core.example_material")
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
