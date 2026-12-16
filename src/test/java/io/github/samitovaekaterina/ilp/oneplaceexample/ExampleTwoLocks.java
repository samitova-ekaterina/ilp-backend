package io.github.samitovaekaterina.ilp.oneplaceexample;

import java.util.function.LongFunction;

/** The one place of example memberships: one change takes both locks, each of the other two forgets one of them. */
public class ExampleTwoLocks {

    private final ExampleGroups groups = new ExampleGroups();

    private final ExampleRows rows = new ExampleRows();

    // The row is locked by a reference to the method, as the joining of a group locks its learning link.
    public ExampleRow leaveUnderBothLocks(long id, ExampleMembership membership) {
        groups.lockById(id);
        LongFunction<ExampleRow> lock = rows::lockById;
        ExampleRow row = lock.apply(id);
        membership.leave();
        return row;
    }

    public void leaveUnderTheGroupLockOnly(long id, ExampleMembership membership) {
        groups.lockById(id);
        membership.leave();
    }

    public void leaveUnderTheRowLockOnly(long id, ExampleMembership membership) {
        rows.lockById(id);
        membership.leave();
    }
}
