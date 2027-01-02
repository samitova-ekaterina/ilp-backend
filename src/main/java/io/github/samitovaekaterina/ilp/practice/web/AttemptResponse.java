package io.github.samitovaekaterina.ilp.practice.web;

import io.github.samitovaekaterina.ilp.practice.service.Attempt;
import io.github.samitovaekaterina.ilp.practice.service.BankWord;
import io.github.samitovaekaterina.ilp.practice.service.ShownPart;
import io.github.samitovaekaterina.ilp.practice.service.ShownTask;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** A task to answer, in the answer to its learner: the right answers are not in it. */
public record AttemptResponse(
        @Schema(description = "The short value that stands for the attempt in addresses.")
        String id,

        @Schema(description = "The moment the task was given.")
        Instant issuedAt,

        AttemptExercise exercise,

        AttemptTask task) {

    static AttemptResponse from(Attempt attempt) {
        return new AttemptResponse(
                attempt.publicCode(),
                attempt.issuedAt(),
                AttemptExercise.from(attempt.task()),
                AttemptTask.from(attempt.task()));
    }

    /** The exercise of the task, with what all its tasks share. */
    @Schema(name = "AttemptExercise")
    public record AttemptExercise(
            @Schema(description = "The short value that stands for the exercise.")
            String id,

            @Schema(description = "The code of the type, such as gap_bank.")
            String type,

            @Schema(
                    types = {"string", "null"},
                    description = "Null when the document gives no instruction.")
            String instruction,

            @Schema(description = "All the words of the bank in the order of the document.")
            List<Word> bank) {

        static AttemptExercise from(ShownTask task) {
            return new AttemptExercise(
                    task.exerciseCode(),
                    task.exerciseType(),
                    task.instruction(),
                    task.bank().stream().map(Word::from).toList());
        }
    }

    /** A word of the bank. */
    @Schema(name = "AttemptBankWord")
    public record Word(String id, String text) {

        static Word from(BankWord word) {
            return new Word(word.id(), word.text());
        }
    }

    /** The task itself. */
    @Schema(name = "AttemptTask")
    public record AttemptTask(
            @Schema(description = "The number of the task in its exercise, from one up.")
            int number,

            @Schema(description = "The text of the task as the document gives it.")
            String text,

            @Schema(description = "The gaps of the task in their order.")
            List<Part> parts) {

        static AttemptTask from(ShownTask task) {
            return new AttemptTask(
                    task.number(),
                    task.text(),
                    task.parts().stream().map(Part::from).toList());
        }
    }

    /** A gap of the task. */
    @Schema(name = "AttemptPart")
    public record Part(
            @Schema(description = "The id by which an answer names the gap.")
            String id,

            @Schema(
                    types = {"integer", "null"},
                    description = "The place of the gap in the text, in characters from zero, or null when it is not "
                            + "known.")
            Integer position,

            @Schema(
                    types = {"string", "null"},
                    description = "The answer of an example, or null in a gap to fill.")
            String value) {

        static Part from(ShownPart part) {
            return new Part(part.id(), part.position(), part.value());
        }
    }
}
