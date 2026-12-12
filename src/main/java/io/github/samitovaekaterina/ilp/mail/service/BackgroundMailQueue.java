package io.github.samitovaekaterina.ilp.mail.service;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Sends the letters one after another in a thread of its own: the time of an answer does not depend on the mail
 * service and so tells nothing about the account. A letter waits in the memory of the application: a restart at
 * that moment loses it, and the person asks for the letter again.
 */
@Service
public class BackgroundMailQueue implements MailQueue, DisposableBean {

    static final Duration WAIT_AT_SHUTDOWN = Duration.ofSeconds(10);

    private static final Logger log = LoggerFactory.getLogger(BackgroundMailQueue.class);

    private final MailService mailService;

    private final ExecutorService sender;

    @Autowired
    public BackgroundMailQueue(MailService mailService) {
        this(mailService, Executors.newSingleThreadExecutor(BackgroundMailQueue::senderThread));
    }

    BackgroundMailQueue(MailService mailService, ExecutorService sender) {
        this.mailService = mailService;
        this.sender = sender;
    }

    /** While the application stops, the letter is sent at once: the caller waits for it. */
    @Override
    public void sendLater(Mail mail) {
        try {
            // A letter that could not be sent changes nothing here: the mail service has written it to the log.
            sender.execute(() -> mailService.send(mail));
        } catch (RejectedExecutionException stopping) {
            // A stopping queue takes no new work, yet a preparation it has taken hands its letter over now: its link
            // is saved already and the earlier one closed, so the letter is sent at once instead of being lost.
            mailService.send(mail);
        }
    }

    @Override
    public void prepareLater(Runnable preparation) {
        try {
            sender.execute(() -> {
                try {
                    preparation.run();
                } catch (RuntimeException failure) {
                    // The thread goes on for the next letters. Only the kind is written: the text may carry an address.
                    log.warn("A letter was not prepared: {}", failure.getClass().getSimpleName());
                }
            });
        } catch (RejectedExecutionException stopping) {
            // Nothing is done yet, so nothing is half done: the answer stays the same, and the person asks again later.
            log.warn("The application stops: a letter was not prepared");
        }
    }

    /**
     * Waits at most {@code WAIT_AT_SHUTDOWN} for the letters already taken to be sent; a letter still waiting then may
     * be lost.
     */
    @Override
    public void destroy() {
        sender.shutdown();
        try {
            if (!sender.awaitTermination(WAIT_AT_SHUTDOWN.toSeconds(), TimeUnit.SECONDS)) {
                log.warn("The application stops with letters that were not sent");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static Thread senderThread(Runnable work) {
        Thread thread = new Thread(work, "mail-queue");
        // Does not keep the application running by itself.
        thread.setDaemon(true);
        return thread;
    }
}
