package io.github.samitovaekaterina.tableexample.shared;

/** A parent outside the module: its open setter opens every table class that inherits it. */
public class OpenBase {

    private String owner;

    public String getOwner() {
        return owner;
    }

    public void setOwner(String owner) {
        this.owner = owner;
    }
}
