package io.github.samitovaekaterina.ilp.mail.service;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Stands in for the queue of letters in tests: keeps what was handed over, at once and in memory. */
public class RecordingMailQueue implements MailQueue {

    private final List<Mail> letters = new CopyOnWriteArrayList<>();

    @Override
    public void sendLater(Mail mail) {
        letters.add(mail);
    }

    // At once: a test sees the letter of a preparation without waiting for the thread that sends letters.
    @Override
    public void prepareLater(Runnable preparation) {
        preparation.run();
    }

    public List<Mail> letters() {
        return List.copyOf(letters);
    }

    public void forgetLetters() {
        letters.clear();
    }
}
