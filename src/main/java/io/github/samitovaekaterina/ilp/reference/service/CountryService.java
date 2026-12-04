package io.github.samitovaekaterina.ilp.reference.service;

import io.github.samitovaekaterina.ilp.reference.model.Country;
import io.github.samitovaekaterina.ilp.reference.repository.CountryRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CountryService {

    private final CountryRepository countryRepository;

    public CountryService(CountryRepository countryRepository) {
        this.countryRepository = countryRepository;
    }

    public List<Country> findAll() {
        return countryRepository.findAllByOrderByNameAsc();
    }
}
