package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;

/**
 * A kind of letter with a link: what the link is for, the screen it opens (after the address of the front end) and
 * the names of the subject and of the text in the files of texts.
 */
public record LinkLetter(LinkPurpose purpose, String screenPath, String subject, String text) {}
