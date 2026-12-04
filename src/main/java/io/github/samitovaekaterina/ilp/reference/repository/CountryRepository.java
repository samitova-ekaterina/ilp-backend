package io.github.samitovaekaterina.ilp.reference.repository;

import io.github.samitovaekaterina.ilp.reference.model.Country;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface CountryRepository extends Repository<Country, Long> {

    List<Country> findAllByOrderByNameAsc();
}
