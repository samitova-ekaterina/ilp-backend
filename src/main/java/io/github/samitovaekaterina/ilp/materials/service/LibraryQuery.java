package io.github.samitovaekaterina.ilp.materials.service;

import java.util.List;

/** Every value of the parameters audience and sort as a request has them; null stands for a parameter it lacks. */
public record LibraryQuery(List<String> audience, List<String> sort) {}
