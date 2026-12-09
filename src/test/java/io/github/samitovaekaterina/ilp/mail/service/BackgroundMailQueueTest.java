package io.github.samitovaekaterina.ilp.mail.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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

    @Test
    void theThreadThatSendsDoesNotKeepTheApplicationRunning() {
        List<String> threads = new CopyOnWriteArrayList<>();
        BackgroundMailQueue queue = new BackgroundMailQueue(letter -> {
            Thread thread = Thread.currentThread();
            threads.add(thread.getName() + " daemon=" + thread.isDaemon());
            return true;
        });

        queue.sendLater(FIRST);
        queue.destroy();

        assertThat(threads).containsExactly("mail-queue daemon=true");
    }

    @Test
    void aPreparationIsDoneInTheThreadOfTheQueueAndTheLetterItHandsOverIsSentAfterIt() throws InterruptedException {
        List<String> threads = new CopyOnWriteArrayList<>();
        CountDownLatch prepared = new CountDownLatch(1);
        BackgroundMailQueue queue = new BackgroundMailQueue(sent);

        queue.prepareLater(() -> {
            threads.add(Thread.currentThread().getName());
            queue.sendLater(FIRST);
            prepared.countDown();
        });

        // The queue is stopped only after the preparation has handed its letter over: a stopped queue takes none.
        assertThat(prepared.await(10, TimeUnit.SECONDS)).isTrue();
        queue.destroy();
        assertThat(threads).containsExactly("mail-queue");
        assertThat(sent.letters()).containsExactly(FIRST);
    }

    @Test
    void aLetterOfAPreparationTakenBeforeTheStopIsSentAlthoughTheQueueTakesNoNewWork() throws InterruptedException {
        ExecutorService sender = Executors.newSingleThreadExecutor();
        BackgroundMailQueue queue = new BackgroundMailQueue(sent, sender);
        CountDownLatch preparationTaken = new CountDownLatch(1);
        CountDownLatch theQueueStops = new CountDownLatch(1);
        queue.prepareLater(() -> {
            preparationTaken.countDown();
            try {
                theQueueStops.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            queue.sendLater(FIRST);
        });
        assertThat(preparationTaken.await(10, TimeUnit.SECONDS)).isTrue();

        // What the stop of the application does first: from now on the queue takes no new work.
        sender.shutdown();
        theQueueStops.countDown();

        assertThat(sender.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        assertThat(sent.letters()).containsExactly(FIRST);
    }

    @Test
    void theOneWhoHandsAPreparationOverDoesNotWaitForIt() {
        CountDownLatch thePreparationMayGoOn = new CountDownLatch(1);
        List<String> done = new CopyOnWriteArrayList<>();
        BackgroundMailQueue queue = new BackgroundMailQueue(sent);

        queue.prepareLater(() -> {
            try {
                thePreparationMayGoOn.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            done.add("prepared");
        });

        // The preparation still waits, and the call above has already returned.
        assertThat(done).isEmpty();
        thePreparationMayGoOn.countDown();
        queue.destroy();
        assertThat(done).containsExactly("prepared");
    }

    @Test
    void aPreparationThatFailsIsWrittenToTheLogByItsKindOnlyAndTheNextLetterIsSent() {
        try (CapturedLog log = CapturedLog.of(BackgroundMailQueue.class)) {
            BackgroundMailQueue queue = new BackgroundMailQueue(sent);

            queue.prepareLater(() -> {
                throw new IllegalStateException("anna@example.com cannot be reached");
            });
            queue.sendLater(SECOND);
            queue.destroy();

            assertThat(sent.letters()).containsExactly(SECOND);
            assertThat(log.lines()).containsExactly("WARN A letter was not prepared: IllegalStateException");
            assertThat(log.everything()).doesNotContain("anna");
        }
    }

    @Test
    void aPreparationHandedOverWhileTheApplicationStopsIsNotTakenAndTheOneWhoHandsItOverGoesOn() {
        List<String> done = new CopyOnWriteArrayList<>();
        try (CapturedLog log = CapturedLog.of(BackgroundMailQueue.class)) {
            BackgroundMailQueue queue = new BackgroundMailQueue(sent);
            queue.destroy();

            // Returns as at any other moment: the request is answered as usual, the person asks again later.
            queue.prepareLater(() -> done.add("prepared"));

            assertThat(log.lines()).containsExactly("WARN The application stops: a letter was not prepared");
        }
        assertThat(done).isEmpty();
    }

    @Test
    void aStopAfterEveryLetterIsSentWritesNothingToTheLog() {
        try (CapturedLog log = CapturedLog.of(BackgroundMailQueue.class)) {
            BackgroundMailQueue queue = new BackgroundMailQueue(sent);
            queue.sendLater(FIRST);

            queue.destroy();

            assertThat(log.lines()).isEmpty();
        }
    }

    @Test
    void aStopWithLettersThatWereNotSentInTimeIsWrittenToTheLog() {
        StuckSender sender = new StuckSender(false);
        try (CapturedLog log = CapturedLog.of(BackgroundMailQueue.class)) {
            new BackgroundMailQueue(sent, sender).destroy();

            assertThat(log.lines()).containsExactly("WARN The application stops with letters that were not sent");
        }
        assertThat(sender.waits).containsExactly(BackgroundMailQueue.WAIT_AT_SHUTDOWN.toSeconds() + " SECONDS");
    }

    @Test
    void aStopThatIsInterruptedLeavesTheMarkOfTheInterruptionOnTheThread() {
        try (CapturedLog log = CapturedLog.of(BackgroundMailQueue.class)) {
            new BackgroundMailQueue(sent, new StuckSender(true)).destroy();

            // Reading the mark also clears it, so it does not reach the next test.
            assertThat(Thread.interrupted()).isTrue();
            assertThat(log.lines()).isEmpty();
        }
    }

    /** A sender that does not finish in the time it is given, or whose wait is interrupted. */
    private static final class StuckSender extends AbstractExecutorService {

        private final boolean interrupted;

        private final List<String> waits = new CopyOnWriteArrayList<>();

        private StuckSender(boolean interrupted) {
            this.interrupted = interrupted;
        }

        @Override
        public void shutdown() {}

        @Override
        public List<Runnable> shutdownNow() {
            return List.of();
        }

        @Override
        public boolean isShutdown() {
            return true;
        }

        @Override
        public boolean isTerminated() {
            return false;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
            waits.add(timeout + " " + unit);
            if (interrupted) {
                throw new InterruptedException();
            }
            return false;
        }

        @Override
        public void execute(Runnable command) {}
    }
}
