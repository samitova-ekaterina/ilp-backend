package io.github.samitovaekaterina.ilp.materials.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** What the document says above the tasks of an exercise: a number and a title, if any, and the instruction. */
@Embeddable
public record ExerciseHeading(
        @Column(name = "number_in_document") String number,
        @Column(name = "title") String title,
        @Column(name = "instruction_text", nullable = false) String instruction) {}
