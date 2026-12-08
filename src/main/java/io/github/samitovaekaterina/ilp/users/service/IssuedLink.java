package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.users.model.AppUser;

/**
 * A new link and its account as they were read in the same operation: the address of the letter is the one the
 * account had when the link was made, not one read earlier.
 */
public record IssuedLink(AppUser owner, String value) {}
