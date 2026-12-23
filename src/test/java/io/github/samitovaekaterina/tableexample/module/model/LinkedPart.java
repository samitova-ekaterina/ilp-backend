package io.github.samitovaekaterina.tableexample.module.model;

import io.github.samitovaekaterina.tableexample.module.persistence.StrayTable;
import jakarta.persistence.Embeddable;
import jakarta.persistence.ManyToOne;

/** A part of a row with a link read at once: the check must look into the parts too. */
@Embeddable
public class LinkedPart {

    @ManyToOne
    StrayTable eagerInAPart;
}
