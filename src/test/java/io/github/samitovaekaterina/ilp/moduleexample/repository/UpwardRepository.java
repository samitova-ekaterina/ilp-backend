package io.github.samitovaekaterina.ilp.moduleexample.repository;

import io.github.samitovaekaterina.ilp.moduleexample.model.ExampleMaterial;
import io.github.samitovaekaterina.ilp.moduleexample.service.ReachesPastAService;
import org.springframework.data.repository.Repository;

/** Calls the layer above it and is not an interface: the rules must name it for both. */
public class UpwardRepository implements Repository<ExampleMaterial, Long> {

    private final ReachesPastAService service = new ReachesPastAService();

    public String callsTheServiceAboveIt() {
        return service.describe();
    }
}
