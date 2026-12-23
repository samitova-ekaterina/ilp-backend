package io.github.samitovaekaterina.ilp.materials.service;

/** The form of an upload as it was sent; a field that was not sent is null. */
public record NewMaterial(
        UploadedFile file, String level, String studyLanguage, String audience, boolean rightsConfirmed) {}
