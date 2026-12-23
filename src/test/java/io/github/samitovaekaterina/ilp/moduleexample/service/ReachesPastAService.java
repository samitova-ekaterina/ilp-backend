package io.github.samitovaekaterina.ilp.moduleexample.service;

import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import io.github.samitovaekaterina.ilp.materials.model.Material;
import io.github.samitovaekaterina.ilp.reference.service.BodySection;

/** Takes a table class of another module and calls the library of schemas itself: the rules must name it. */
public class ReachesPastAService {

    public String describe() {
        // The service of another module is open to everyone.
        return BodySection.BODY.getWord();
    }

    public Long takesATableClassOfAnotherModule(Material material) {
        return material.getId();
    }

    public SchemaRegistry callsTheLibraryItself() {
        return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
    }
}
