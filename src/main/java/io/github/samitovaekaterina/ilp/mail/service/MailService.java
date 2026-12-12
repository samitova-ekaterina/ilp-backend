package io.github.samitovaekaterina.ilp.mail.service;

/** Hands letters over to the mail service; a failure is answered with false, never with an error. */
public interface MailService {

    boolean send(Mail mail);
}
