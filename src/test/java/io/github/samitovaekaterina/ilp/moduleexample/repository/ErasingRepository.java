package io.github.samitovaekaterina.ilp.moduleexample.repository;

import io.github.samitovaekaterina.ilp.moduleexample.model.ExampleMaterial;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.Repository;

/** Has the right parent and deletes in three ways: the rule must name each and leave the other methods alone. */
@NoRepositoryBean
public interface ErasingRepository extends Repository<ExampleMaterial, Long> {

    ExampleMaterial save(ExampleMaterial material);

    Optional<ExampleMaterial> findById(Long id);

    void deleteById(Long id);

    int removeByName(String name);

    @Modifying
    @Query("DELETE FROM ExampleMaterial m WHERE m.name = :name")
    int clean(String name);
}
