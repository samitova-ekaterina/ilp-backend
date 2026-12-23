package io.github.samitovaekaterina.tableexample.module.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** A table class outside the package of table classes: the rule must know it by its mark. */
// The whole example lies outside the packages of the application, or its tests would look for this table.
@Entity
public class StrayTable {

    @Id
    private Long id;

    private String note;

    public Long getId() {
        return id;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}
