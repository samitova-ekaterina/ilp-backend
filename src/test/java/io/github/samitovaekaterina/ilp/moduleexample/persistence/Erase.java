package io.github.samitovaekaterina.ilp.moduleexample.persistence;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.springframework.data.jpa.repository.Query;

/** A mark that carries a deletion: Spring Data runs its query for a method that has the mark. */
@Retention(RetentionPolicy.RUNTIME)
@Query("DELETE FROM ExampleMaterial m WHERE m.name = ?1")
public @interface Erase {}
