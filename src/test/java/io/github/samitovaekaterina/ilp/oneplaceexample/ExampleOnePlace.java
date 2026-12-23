package io.github.samitovaekaterina.ilp.oneplaceexample;

import java.util.List;

/** The one place that may change an example row: one of its changes keeps the rule, the other forgets the lock. */
public class ExampleOnePlace {

    private final ExampleRows rows = new ExampleRows();

    public void changeUnderTheLock(long id, String name) {
        locked(id).changeName(name);
    }

    public void changeWithoutTheLock(long id, String name) {
        rows.findById(id).changeName(name);
    }

    // A new row is not in the database yet, so there is nothing to lock.
    public ExampleRow createWithoutALock(String name) {
        return ExampleRow.named(name);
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
}
