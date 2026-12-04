package io.github.samitovaekaterina.ilp.users.service;

public interface LeakedPasswordService {

    /** Returns false also when the service could not be asked: a failure never throws. */
    boolean isLeaked(String password);
}
