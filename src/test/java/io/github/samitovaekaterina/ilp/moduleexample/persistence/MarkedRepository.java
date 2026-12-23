package io.github.samitovaekaterina.ilp.moduleexample.persistence;

import io.github.samitovaekaterina.ilp.moduleexample.model.ExampleMaterial;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.RepositoryDefinition;

/** A repository by its mark alone, without a parent and outside the package of repositories: the rule must name it. */
@NoRepositoryBean
@RepositoryDefinition(domainClass = ExampleMaterial.class, idClass = Long.class)
public interface MarkedRepository {

    void deleteById(Long id);
}
