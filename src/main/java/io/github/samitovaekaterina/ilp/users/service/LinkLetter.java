package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;

/** A kind of letter with a link: its purpose, its screen and the names of its subject and text. */
public record LinkLetter(LinkPurpose purpose, String screenPath, String subject, String text) {}
