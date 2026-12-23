package io.github.samitovaekaterina.ilp.materials.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** The file of a material: its key in the file storage and what the upload learned about it. */
@Embeddable
public record MaterialFile(
        @Column(name = "file_location", nullable = false) String location,
        @Column(name = "file_size_bytes", nullable = false) int sizeBytes,
        @Column(name = "page_count", nullable = false) int pageCount,
        @Column(name = "has_text_layer", nullable = false) boolean hasTextLayer) {}
