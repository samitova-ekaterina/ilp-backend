package io.github.samitovaekaterina.ilp.materials.web;

/** The limits of an upload. */
public record UploadLimitsResponse(int maxFileSizeBytes, int maxPageCount) {}
