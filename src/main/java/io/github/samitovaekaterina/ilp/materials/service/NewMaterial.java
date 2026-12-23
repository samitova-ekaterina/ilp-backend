package io.github.samitovaekaterina.ilp.materials.service;

/** The form of an upload as it was sent; the file is null when the form has none. */
public record NewMaterial(UploadedFile file, String level, String studyLanguage, boolean rightsConfirmed) {}
