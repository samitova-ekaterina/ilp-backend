package io.github.samitovaekaterina.tableexample.module.model;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;

/** A table class whose key has a part with a link read at once: the check must look into the key too. */
@Entity
public class TableWithALinkInItsKey {

    @EmbeddedId
    LinkedPart id;
}
