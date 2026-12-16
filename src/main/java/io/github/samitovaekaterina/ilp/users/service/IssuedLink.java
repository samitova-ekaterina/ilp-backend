package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.users.model.AppUser;

/** A new link and its account read in the same operation, so the letter goes to the current address. */
public record IssuedLink(AppUser owner, String value) {}
