package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.Material;

/** A material just saved, and whether an own course of its owner was created for it. */
record SavedMaterial(Material material, boolean courseCreated) {}
