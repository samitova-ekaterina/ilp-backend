package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.Country;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The countries in the database. */
public interface CountryRepository extends Repository<Country, Long> {

    List<Country> findAllByOrderByNameAsc();

    Optional<Country> findByCode(String code);
}
