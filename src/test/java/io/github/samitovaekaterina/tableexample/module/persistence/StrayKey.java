package io.github.samitovaekaterina.tableexample.module.persistence;

import jakarta.persistence.Embeddable;

/** A key of a table class outside the package of table classes: the rule must know it by its mark. */
@Embeddable
public class StrayKey {

    private String note;

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}
