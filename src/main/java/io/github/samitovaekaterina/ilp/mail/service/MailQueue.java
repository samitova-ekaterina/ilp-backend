package io.github.samitovaekaterina.ilp.mail.service;

/** Takes letters to be sent in the background, so that the answer does not wait for the mail service. */
public interface MailQueue {

    /** Takes a letter to be sent in the background. The caller does not wait. */
    void sendLater(Mail mail);

    /**
     * Takes the work that ends in a letter, to be done in the background. The caller does not wait. While the
     * application stops, it does not take the work and only writes a line to the log. The answer to the user stays the
     * same.
     */
    void prepareLater(Runnable preparation);
}
