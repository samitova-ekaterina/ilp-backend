package io.github.samitovaekaterina.tableexample.module.model;

import io.github.samitovaekaterina.tableexample.module.persistence.StrayTable;
import jakarta.persistence.CascadeType;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.SecondaryTable;
import java.util.List;
import org.hibernate.annotations.Cascade;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;
import org.hibernate.annotations.NotFound;
import org.hibernate.annotations.NotFoundAction;

/** Links read at once and links with a cascade: the check must name each of them and leave the lazy ones alone. */
@Entity
@SecondaryTable(name = "second_table")
public class LinkedTable {

    @Id
    Long id;

    // Without a word about it such a link is read at once.
    @ManyToOne
    StrayTable eagerWithoutAWord;

    @OneToOne(optional = false)
    StrayTable eagerOneToOne;

    @OneToMany(fetch = FetchType.EAGER)
    List<StrayTable> eagerList;

    @ManyToOne
    @JoinColumn(table = "second_table")
    StrayTable eagerInASecondTable;

    // The marks of Hibernate below are stronger than the word LAZY.
    @ManyToOne(fetch = FetchType.LAZY)
    @Fetch(FetchMode.JOIN)
    StrayTable eagerByAJoin;

    @ManyToOne(fetch = FetchType.LAZY)
    @NotFound(action = NotFoundAction.IGNORE)
    StrayTable eagerBecauseARowMayBeMissing;

    @ManyToMany(cascade = CascadeType.REMOVE)
    List<StrayTable> withACascade;

    @ManyToOne(fetch = FetchType.LAZY)
    // Hibernate still obeys this old mark, so it is here on purpose.
    @SuppressWarnings({"removal", "java:S5738"})
    @Cascade(org.hibernate.annotations.CascadeType.REMOVE)
    StrayTable withACascadeOfHibernate;

    @OneToOne(fetch = FetchType.LAZY, orphanRemoval = true)
    StrayTable withTheRemovalOfOrphans;

    @Embedded
    LinkedPart part;

    @ElementCollection
    List<LinkedPart> parts;

    @ManyToOne(fetch = FetchType.LAZY)
    StrayTable lazy;

    @ManyToMany
    List<StrayTable> lazyList;
}
