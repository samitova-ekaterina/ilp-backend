package io.github.samitovaekaterina.ilp.common.error;

import java.time.Duration;
import java.util.Map;

/** A request the application refuses for a reason from the list of error names. */
public class RefusalException extends RuntimeException {

    private final ErrorCode errorCode;

    private final Duration retryAfter;

    private final transient Map<String, Object> details;

    public RefusalException(ErrorCode errorCode) {
        this(errorCode, null, Map.of());
    }

    /** Creates a refusal that passes with time. The answer tells the client how long to wait. */
    public RefusalException(ErrorCode errorCode, Duration retryAfter) {
        this(errorCode, retryAfter, Map.of());
    }

    /** Creates a refusal whose answer has more fields, which the screen needs. No typed value may be among them. */
    public RefusalException(ErrorCode errorCode, Map<String, Object> details) {
        this(errorCode, null, details);
    }

    private RefusalException(ErrorCode errorCode, Duration retryAfter, Map<String, Object> details) {
        super(errorCode.getCode());
        this.errorCode = errorCode;
        this.retryAfter = retryAfter;
        this.details = Map.copyOf(details);
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public Duration getRetryAfter() {
        return retryAfter;
    }

    public Map<String, Object> getDetails() {
        return details;
    }
}
