package io.github.samitovaekaterina.ilp.oneplaceexample;

/** The one place that may change an example row: one of its changes keeps the rule, the other forgets the lock. */
public class ExampleOnePlace {

    private final ExampleRows rows = new ExampleRows();

    public void changeUnderTheLock(long id, String name) {
        locked(id).changeName(name);
    }

    public void changeWithoutTheLock(long id, String name) {
        rows.findById(id).changeName(name);
    }

    // The lock is reached through a method of the same class, as in the real one place.
    private ExampleRow locked(long id) {
        return rows.lockById(id);
    }
}
