package io.github.samitovaekaterina.ilp.common.log;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;

/** Important events and refusals in the application log, written one way. A user is only a number here. */
public final class EventLog {

    private final Logger log;

    private EventLog(Logger log) {
        this.log = log;
    }

    public static EventLog of(Class<?> owner) {
        return new EventLog(LoggerFactory.getLogger(owner));
    }

    /** Something a person has done. */
    public void event(String action, Long userId) {
        log.atInfo()
                .addKeyValue("event.action", action)
                .addKeyValue("event.outcome", "success")
                .addKeyValue("user.id", userId)
                .log("{}: user {}", action, userId);
    }

    /** Something the application has refused, by the name of the refusal; the user is given when one is known. */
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
