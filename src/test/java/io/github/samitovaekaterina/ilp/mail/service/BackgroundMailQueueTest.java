package io.github.samitovaekaterina.ilp.mail.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class BackgroundMailQueueTest {

    private static final Mail FIRST = new Mail("anna@example.com", "The first", "Text");
    private static final Mail SECOND = new Mail("boris@example.com", "The second", "Text");

    private final RecordingMailService sent = new RecordingMailService();

    @Test
    void theLettersAreSentInTheOrderTheyWereHandedOver() {
        BackgroundMailQueue queue = new BackgroundMailQueue(sent);

        queue.sendLater(FIRST);
        queue.sendLater(SECOND);
        // Stopping waits for the letters already taken, so the test sees them without guessing a time.
        queue.destroy();

        assertThat(sent.letters()).containsExactly(FIRST, SECOND);
    }

    @Test
    void theOneWhoHandsALetterOverDoesNotWaitForTheMailService() {
        CountDownLatch theMailServiceMayAnswer = new CountDownLatch(1);
        BackgroundMailQueue queue = new BackgroundMailQueue(letter -> {
            try {
                theMailServiceMayAnswer.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return sent.send(letter);
        });

        queue.sendLater(FIRST);

        // The mail service has not answered yet, and the call above has already returned.
        assertThat(sent.letters()).isEmpty();
        theMailServiceMayAnswer.countDown();
        queue.destroy();
        assertThat(sent.letters()).containsExactly(FIRST);
    }
}
