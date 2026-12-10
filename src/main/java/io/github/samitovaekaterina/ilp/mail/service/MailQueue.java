package io.github.samitovaekaterina.ilp.mail.service;

public interface MailQueue {

    /** Takes a letter to be sent after the request that caused it is answered; the caller does not wait. */
    void sendLater(Mail mail);

    /**
     * Takes the work that ends in a letter, such as finding the recipient and writing the text, to be done after the
     * request is answered as well; the caller does not wait, and the answer takes no longer when a letter follows.
     * While the application stops, the work is not taken: it is written to the log, and the answer stays the same.
     */
    void prepareLater(Runnable preparation);
}
