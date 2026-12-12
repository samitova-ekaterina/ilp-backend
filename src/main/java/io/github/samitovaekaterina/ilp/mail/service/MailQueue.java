package io.github.samitovaekaterina.ilp.mail.service;

/** Takes letters to be sent in the background, so that the answer does not wait for the mail service. */
public interface MailQueue {

    /** Takes a letter to be sent in the background; the caller does not wait. */
    void sendLater(Mail mail);

    /**
     * The work that ends in a letter is done in the background; the caller does not wait. While the application stops,
     * the work is not taken: only a line goes to the log, and the answer stays the same.
     */
    void prepareLater(Runnable preparation);
}
