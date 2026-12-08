package io.github.samitovaekaterina.ilp.mail.service;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Stands in for the mail service in tests: keeps the letters in memory instead of sending them. */
public class RecordingMailService implements MailService {

    private final List<Mail> letters = new CopyOnWriteArrayList<>();

    private volatile boolean failing;

    @Override
    public boolean send(Mail mail) {
        if (failing) {
            return false;
        }
        letters.add(mail);
        return true;
    }

    /** From now on no letter is sent; as the real service does, the stand-in reports it and does not throw. */
    public void failFromNowOn() {
        failing = true;
    }

    public List<Mail> letters() {
        return List.copyOf(letters);
    }

    public void forgetLetters() {
        letters.clear();
    }
}
