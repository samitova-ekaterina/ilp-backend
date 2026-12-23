package io.github.samitovaekaterina.ilp.moduleexample.repository;

import io.github.samitovaekaterina.ilp.moduleexample.model.ExampleMaterial;
import io.github.samitovaekaterina.ilp.moduleexample.persistence.Erase;
import io.github.samitovaekaterina.ilp.moduleexample.persistence.Latest;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.Repository;

/** Has the right parent and deletes in many ways: the rule must name each and leave the other methods alone. */
@NoRepositoryBean
public interface ErasingRepository extends Repository<ExampleMaterial, Long> {

    ExampleMaterial save(ExampleMaterial material);

    Optional<ExampleMaterial> findById(Long id);

    void deleteById(Long id);

    int removeByName(String name);

    @Modifying
    @Query("DELETE FROM ExampleMaterial m WHERE m.name = :name")
    int clean(String name);

    @Modifying
    @NativeQuery("TRUNCATE core.example_material")
    void empty();

    // The text of this query lies with the table class.
    @Modifying
    @Query(name = "ExampleMaterial.sweep")
    int findAndSweep(String name);

    // The mark carries the text, and the name says only half of what the method does.
    @Modifying
    @Erase
    int findAndErase(String name);

    // The mark alone hides the query: nothing else here breaks the rule.
    @Latest
    Optional<ExampleMaterial> findByAMark(String name);

    // A change without a text: only this mark tells that the name is not the query.
    @Modifying
    int findAndChange(String name);

    // Nothing here shows what the procedure of the database does.
    @Procedure("core.example_procedure")
    void findAndCall(String name);

    // The library would look for a query with the name of this method in a file.
    void wipe(String name);

    @Query("SELECT m FROM ExampleMaterial m WHERE m.name = :name")
    Optional<ExampleMaterial> newest(String name);

    long countByName(String name);
}
