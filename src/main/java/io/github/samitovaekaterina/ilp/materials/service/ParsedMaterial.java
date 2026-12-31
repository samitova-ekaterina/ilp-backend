package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import io.github.samitovaekaterina.ilp.materials.model.ShownRun;

/** A parsed material of the user with the run whose exercises it shows. */
record ParsedMaterial(MaterialRow row, ShownRun run) {}
