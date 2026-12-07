package io.github.samitovaekaterina.ilp.mail.service;

public interface MailQueue {

    /** Takes a letter to be sent after the request that caused it is answered; the caller does not wait. */
    void sendLater(Mail mail);
}
