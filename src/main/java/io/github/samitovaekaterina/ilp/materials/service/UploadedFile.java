package io.github.samitovaekaterina.ilp.materials.service;

import org.springframework.core.io.Resource;

/** A file as the user sent it: the name on the computer of the user and the content. */
public record UploadedFile(String name, Resource content) {}
