package io.github.samitovaekaterina.tableexample.module.model;

import io.github.samitovaekaterina.tableexample.module.persistence.StrayTable;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

/** A table class with a link for its key: such a link lies apart from the others, and the check must find it. */
@Entity
public class TableWithALinkForAKey {

    @Id
    @ManyToOne(cascade = CascadeType.REMOVE)
    StrayTable eagerKey;
}
