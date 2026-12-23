package io.github.samitovaekaterina.ilp.moduleexample;

import io.github.samitovaekaterina.ilp.moduleexample.model.ExampleMaterial;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.NoRepositoryBean;

/** Gets every deletion from its parent and lies outside the package of repositories: the rule must name it. */
@NoRepositoryBean
public interface WideRepository extends CrudRepository<ExampleMaterial, Long> {}
