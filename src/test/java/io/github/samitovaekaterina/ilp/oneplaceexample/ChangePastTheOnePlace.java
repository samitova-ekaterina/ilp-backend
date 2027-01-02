package io.github.samitovaekaterina.ilp.oneplaceexample;

import io.github.samitovaekaterina.tableexample.module.model.LinkedTable;
import java.util.function.Consumer;

/** Changes an example row itself, though it is not the one place: the rule must name this class. */
public class ChangePastTheOnePlace {

    public String rename(ExampleRow row) {
        row.changeName("changed past the one place");
        // Reading is free for everyone.
        return row.isNamed() ? row.getName() : "";
    }

    public void clear(ExampleRow row) {
        ExampleRow.clear(row);
    }

    public ExampleRow create(String name) {
        return ExampleRow.named(name);
    }

    public ExampleRow createFor(LinkedTable owner) {
        return ExampleRow.ofAnOwner(owner, "new");
    }

    public Consumer<String> renameByAReference(ExampleRow row) {
        return row::changeName;
    }
}
