package io.github.samitovaekaterina.ilp.users.service;

/** Tells whether a password is among the leaked ones known outside the project. */
public interface LeakedPasswordService {

    /** Asks a service outside the project; false also when it could not be asked, never an error. */
    boolean isLeaked(String password);
}
