package io.github.samitovaekaterina.ilp.common.log;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.Objects;
import org.slf4j.LoggerFactory;

/** What a class writes to the log while a test runs: the lines themselves, not the text of the console. */
public final class CapturedLog implements AutoCloseable {

    private final Logger logger;

    private final ListAppender<ILoggingEvent> records = new ListAppender<>();

    private CapturedLog(Logger logger) {
        this.logger = logger;
        records.start();
        logger.addAppender(records);
    }

    public static CapturedLog of(Class<?> owner) {
        return new CapturedLog((Logger) LoggerFactory.getLogger(owner));
    }

    /** What every class of one package writes: for a check of several classes at once. */
    public static CapturedLog ofThePackageOf(Class<?> owner) {
        return new CapturedLog((Logger) LoggerFactory.getLogger(owner.getPackageName()));
    }

    /** Every line as "LEVEL text". */
    public List<String> lines() {
        return records.list.stream()
                .map(record -> record.getLevel() + " " + record.getFormattedMessage())
                .toList();
    }

    /** The named fields of a line, as "name=value": they go to the log as fields of their own on the hosting. */
    public List<String> fieldsOf(int line) {
        ILoggingEvent record = records.list.get(line);
        // A line written without named fields has none: the logger gives no list for it at all.
        if (record.getKeyValuePairs() == null) {
            return List.of();
        }
        return record.getKeyValuePairs().stream()
                .map(pair -> pair.key + "=" + pair.value)
                .toList();
    }

    /** The message of the cause of every line that has one. */
    public List<String> causes() {
        return records.list.stream()
                .map(ILoggingEvent::getThrowableProxy)
                .filter(Objects::nonNull)
                .map(IThrowableProxy::getMessage)
                .toList();
    }

    /** Everything written, lines and fields together: for a check that something is nowhere in the log. */
    public String everything() {
        StringBuilder text = new StringBuilder();
        for (int line = 0; line < records.list.size(); line++) {
            text.append(lines().get(line)).append(' ').append(fieldsOf(line)).append('\n');
        }
        return text.toString();
    }

    @Override
    public void close() {
        logger.detachAppender(records);
    }
}
