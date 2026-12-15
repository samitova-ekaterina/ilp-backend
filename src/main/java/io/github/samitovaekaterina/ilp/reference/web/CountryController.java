package io.github.samitovaekaterina.ilp.reference.web;

import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.reference.service.CountryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The list of countries a user chooses from at registration. */
@RestController
@Tag(name = "Countries")
@RequestMapping("/api/v1/countries")
public class CountryController {

    private final CountryService countryService;

    public CountryController(CountryService countryService) {
        this.countryService = countryService;
    }

    // Not "findAll": the API description names an operation by its method, and that name belongs to the languages.
    @GetMapping
    @ApiResponse(responseCode = "200", description = "The list of countries, sorted by name.")
    @Refuses({})
    @Operation(summary = "List the countries", description = "Returns the countries to choose from at registration.")
    public List<CountryResponse> findAllCountries() {
        return countryService.findAll().stream().map(CountryResponse::from).toList();
    }
}
