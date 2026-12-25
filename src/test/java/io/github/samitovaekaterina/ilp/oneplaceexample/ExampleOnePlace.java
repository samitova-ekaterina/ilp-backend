package io.github.samitovaekaterina.ilp.oneplaceexample;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/** The one place that may change an example row: one of its changes keeps the rule, the other forgets the lock. */
public class ExampleOnePlace {

    private final ExampleRows rows = new ExampleRows();

    public void changeUnderTheLock(long id, String name) {
        locked(id).changeName(name);
    }

    public void changeUnderTheLockOfItsOwnMethodOfThatName(long id, String name) {
        lockById(id).changeName(name);
    }

    public void changeWithoutTheLock(long id, String name) {
        rows.findById(id).changeName(name);
    }

    // A new row is not in the database yet, so there is nothing to lock.
    public ExampleRow createWithoutALock(String name) {
        return ExampleRow.named(name);
    }

    public ExampleRow createWithEveryPlainValueWithoutALock(Instant moment) {
        return ExampleRow.ofEveryPlainValue(1, 2L, "new", moment, TimeUnit.DAYS);
    }

    // The name is the one of a change, but the text and the text make a new row.
    public ExampleRow createByTheNameOfAChangeWithoutALock(String first, String second) {
        return ExampleRow.changeName(first, second);
    }

    public void changeAfterTheSearchOfTheSameNameAsTheLocking(String wanted, String name) {
        locked(wanted).changeName(name);
    }

    public void changeAfterASearchOfTheStoreByTheNameOfTheLock(String wanted, String name) {
        rows.lockById(wanted).changeName(name);
    }

    public void changeAfterAReferenceToThatSearch(String wanted, String name) {
        Function<String, ExampleRow> search = rows::lockById;
        search.apply(wanted).changeName(name);
    }

    public void changeByAMethodOfTheParentWithoutTheLock(long id) {
        rows.findById(id).touch();
    }

    public void changeAnythingByAStaticMethodWithoutTheLock(long id) {
        ExampleRow.clear(rows.findById(id));
    }

    public ExampleRow changeByItsOwnAnswerWithoutTheLock(long id) {
        return rows.findById(id).withoutAName();
    }

    public ExampleRow changeByAStaticMethodWithoutTheLock(long id, String name) {
        return ExampleRow.renamed(rows.findById(id), name);
    }

    public void changeSeveralByAStaticMethodWithoutTheLock(long id, String name) {
        ExampleRow.renameAll(List.of(rows.findById(id)), name);
    }

    // The lock is reached through a method of the same class, as in the real one place.
    private ExampleRow locked(long id) {
        return rows.lockById(id);
    }

    // The name is the one of the lock itself, and the lock is one step deeper.
    private ExampleRow lockById(long id) {
        return locked(id);
    }

    // Only the name is the same: this one locks nothing.
    private ExampleRow locked(String wanted) {
        return rows.findById(wanted.length());
    }
}
