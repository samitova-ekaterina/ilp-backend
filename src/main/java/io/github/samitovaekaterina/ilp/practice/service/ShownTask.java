package io.github.samitovaekaterina.ilp.practice.service;

import java.util.List;

/** A task with its exercise as a learner sees it before the answer, where the instruction may be null. */
public record ShownTask(
        String exerciseCode,
        String exerciseType,
        String instruction,
        List<BankWord> bank,
        int number,
        String text,
        List<ShownPart> parts) {

    public ShownTask {
        bank = List.copyOf(bank);
        parts = List.copyOf(parts);
    }
}
