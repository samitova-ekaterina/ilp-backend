package io.github.samitovaekaterina.ilp.moduleexample.persistence;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.springframework.data.jpa.repository.Query;

/** A mark that carries a reading: the rule must not take the name of the method for the query. */
@Retention(RetentionPolicy.RUNTIME)
@Query("SELECT m FROM ExampleMaterial m WHERE m.name = ?1")
public @interface Latest {}
