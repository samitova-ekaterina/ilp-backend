package io.github.samitovaekaterina.tableexample.module.model;

import io.github.samitovaekaterina.tableexample.module.persistence.StrayTable;
import jakarta.persistence.CascadeType;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import java.util.List;

/** Links read at once and a link with a cascade: the rule must name each of them and leave the lazy ones alone. */
public class LinkedTable {

    // Without a word about it such a link is read at once.
    @ManyToOne
    StrayTable eagerWithoutAWord;

    @OneToOne(optional = false)
    StrayTable eagerOneToOne;

    @OneToMany(fetch = FetchType.EAGER)
    List<StrayTable> eagerList;

    @ManyToMany(cascade = CascadeType.REMOVE)
    List<StrayTable> withACascade;

    @ManyToOne(fetch = FetchType.LAZY)
    StrayTable lazy;
}
