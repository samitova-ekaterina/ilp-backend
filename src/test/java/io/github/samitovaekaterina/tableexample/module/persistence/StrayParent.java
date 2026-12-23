package io.github.samitovaekaterina.tableexample.module.persistence;

import jakarta.persistence.MappedSuperclass;

/** A parent of table classes outside their package: the rule must know it by its mark. */
@MappedSuperclass
public class StrayParent {

    private String note;

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}
