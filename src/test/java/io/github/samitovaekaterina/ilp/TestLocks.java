package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Requests at once, played by threads: the first stops in the middle of its operation on purpose and holds the rows it
 * has locked. That another request waits is told by the database itself, not by a time: a lock asked for and not got.
 */
public final class TestLocks implements AutoCloseable {

    // Only the border of a test that has gone wrong: a test that works goes on as soon as the database tells it to.
    public static final Duration AT_MOST = Duration.ofSeconds(10);

    private final ExecutorService threads = Executors.newCachedThreadPool();

    private final CountDownLatch theFirstHoldsTheRow = new CountDownLatch(1);

    private final CountDownLatch theFirstMayFinish = new CountDownLatch(1);

    private final TransactionTemplate oneOperation;

    public TestLocks(PlatformTransactionManager transactionManager) {
        this.oneOperation = new TransactionTemplate(transactionManager);
    }

    /** The first request: its step locks the row, then its operation stays open until the test lets it finish. */
    public Future<?> holdTheRowAfter(Runnable step) throws InterruptedException {
        Future<?> first = threads.submit(() -> oneOperation.executeWithoutResult(operation -> {
            step.run();
            waitInTheMiddle();
        }));
        assertThat(theFirstHoldsTheRow.await(AT_MOST.toSeconds(), TimeUnit.SECONDS))
                .isTrue();
        return first;
    }

    /** A request beside the first one, in a thread of its own. */
    public Future<?> meanwhile(Runnable request) {
        return threads.submit(request);
    }

    /** A request beside the first one, in a thread of its own, with its answer. */
    public <T> Future<T> meanwhile(Callable<T> request) {
        return threads.submit(request);
    }

    /** Asks the database until it shows that many locks asked for and not got: so many requests wait. */
    public void waitUntilWaiting(int requests) throws InterruptedException {
        long border = System.nanoTime() + AT_MOST.toNanos();
        while (IntegrationTestBase.asOwner()
                        .queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class)
                < requests) {
            if (System.nanoTime() > border) {
                throw new AssertionError("Fewer requests than " + requests + " wait for a locked row");
            }
            Thread.sleep(10);
        }
    }

    public void letTheFirstFinish() {
        theFirstMayFinish.countDown();
    }

    /** First of all after a test: a thread left waiting would keep its rows locked, and a removal would wait for it. */
    @Override
    public void close() {
        theFirstMayFinish.countDown();
        threads.shutdownNow();
    }

    // Tells the test that the row is locked and keeps the operation open until the test lets it finish.
    private void waitInTheMiddle() {
        theFirstHoldsTheRow.countDown();
        try {
            theFirstMayFinish.await(AT_MOST.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
