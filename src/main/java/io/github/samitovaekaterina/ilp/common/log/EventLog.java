package io.github.samitovaekaterina.ilp.common.log;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;

/** Important events and refusals in the application log, written one way; a user is only a number here. */
public final class EventLog {

    private final Logger log;

    private EventLog(Logger log) {
        this.log = log;
    }

    public static EventLog of(Class<?> owner) {
        return new EventLog(LoggerFactory.getLogger(owner));
    }

    public void event(String action, Long userId) {
        log.atInfo()
                .addKeyValue("event.action", action)
                .addKeyValue("event.outcome", "success")
                .addKeyValue("user.id", userId)
                .log("{}: user {}", action, userId);
    }

    /**
     * Writes a failed action of the server to the event log, with the cause. The named value is what is needed to finish
     * the action by hand.
     */
    public void failure(String action, String name, String value, Exception cause) {
        log.atError()
                .addKeyValue("event.action", action)
                .addKeyValue("event.outcome", "failure")
                .addKeyValue(name, value)
                .setCause(cause)
                .log("{} failed: {} {}", action, name, value);
    }

    /**
     * Writes the refusal of an action to the event log, with the reason. The number of the user is null when the user
     * is not known.
     */
    public void refusal(String action, ErrorCode reason, Long userId) {
        LoggingEventBuilder line = log.atWarn()
                .addKeyValue("event.action", action)
                .addKeyValue("event.outcome", "failure")
                .addKeyValue("event.reason", reason.getCode());
        if (userId == null) {
            line.log("{} refused: {}", action, reason.getCode());
        } else {
            line.addKeyValue("user.id", userId).log("{} refused: {}, user {}", action, reason.getCode(), userId);
        }
    }
}
