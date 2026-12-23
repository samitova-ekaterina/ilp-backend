package io.github.samitovaekaterina.ilp.materials.service;

/** The form of an upload, where a word not sent is null and a confirmation not given is false. */
public record NewMaterial(
        UploadedFile file, String level, String studyLanguage, String audience, boolean rightsConfirmed) {}
